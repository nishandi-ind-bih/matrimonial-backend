# Architecture

## Design Philosophy

**Modular Monolith** — a single Spring Boot application with clean package boundaries (`com.platform.{auth,profile,matchmaking,chat,search,notification}`). Each package owns its own controllers, services, repositories, and entities with no cross-package repository access.

Chosen over microservices because:
- Shared PostgreSQL eliminates distributed transaction complexity
- WebSocket connections are managed in-process (no sticky session or external broker needed at MVP)
- Small team — microservices DevOps overhead is premature
- Package boundaries map directly to future service extraction if traffic demands it

---

## System Overview

```
┌──────────────────────────────────────────┐
│        React SPA / Android App           │
└──────────────────┬───────────────────────┘
                   │ HTTPS / WSS
          ┌────────▼────────┐
          │  CloudFront CDN │◄── S3 (static assets + photos)
          └────────┬────────┘
                   │
    ┌──────────────▼──────────────┐
    │  Application Load Balancer  │  (WebSocket pass-through enabled)
    └──────────────┬──────────────┘
                   │
    ┌──────────────▼──────────────────────────────┐
    │         ECS Fargate — Spring Boot           │
    │                                             │
    │  ┌─────────────┐  ┌──────────────────────┐  │
    │  │  REST APIs  │  │  STOMP WebSocket     │  │
    │  │  /api/**    │  │  /ws/chat (SockJS)   │  │
    │  └─────────────┘  └──────────────────────┘  │
    │                                             │
    │  ┌─────────────────────────────────────┐    │
    │  │  SSE  /api/notifications/stream     │    │
    │  └─────────────────────────────────────┘    │
    └──────────────┬──────────────┬───────────────┘
                   │              │
      ┌────────────▼──┐    ┌──────▼────────────┐
      │  RDS           │    │  ElastiCache      │
      │  PostgreSQL 16 │    │  Redis 7          │
      │  + PostGIS     │    │  (OTP, tokens,    │
      └────────────────┘    │   rate limits)    │
                            └───────────────────┘
```

---

## Security & Privacy Architecture

### PII Visibility Model

All sensitive user data follows a strict two-tier model:

```
Tier 1 — Public snapshot (plaintext JSONB)
  display_name, age, religion, caste, city, bio, condition_type

Tier 2 — Private PII (AES-256-GCM encrypted BYTEA)
  email, mobile number, photo URL

PII revealed only when ALL conditions are true:
  1. matchmaking_requests.status = 'accepted'
  2. receiver.profile.private_data_visible = TRUE
  3. Both users have is_verified = TRUE
```

### Encryption Strategy

| What | How |
|---|---|
| Email, mobile, photo URL | AES-256-GCM, master key from AWS Secrets Manager |
| Chat messages | AES-256-GCM, per-connection key stored encrypted with master key |
| PII snapshot in match requests | AES-256-GCM, same master key |
| Search/lookup fields | SHA-256 hash — never search on plaintext |
| OTP values | SHA-256 hash stored in Redis — raw OTP never persisted |
| Refresh tokens | SHA-256 hash stored in DB and Redis |

**Why application-level encryption (not pgcrypto):** Keeps plaintext out of PostgreSQL query logs, slow query logs, and WAL replication streams. The database only ever sees ciphertext.

**Ciphertext format:** `[12-byte random IV][ciphertext][16-byte GCM auth tag]` — all concatenated into a single `BYTEA` column with an `encrypted_` prefix naming convention.

### Auth Flow

```
1. User clicks "Sign in with Google / Facebook"
2. OAuth2 PKCE flow
   → browser redirects to provider
   → provider returns auth code
   → backend exchanges code for tokens
   → fetches email + provider_id from userinfo endpoint
3. User record created or fetched (matched on provider + provider_id)
4. OTP sent to registered Indian mobile via Twilio (DLT-compliant)
   → if new user: frontend collects mobile first, then OTP sent
5. OTP verified (6-digit, 10-min expiry, 5-attempt lockout)
   → account_status set to 'active'
   → mobile_verified = true
6. JWT issued (RS256, 15-min expiry)
   + Refresh token (256-bit random, 30-day, rotated on each use)
   → JWT returned in response body
   → Refresh token set as HttpOnly Secure SameSite=Strict cookie
     (path restricted to /api/auth/token/refresh)
7. Silent refresh: Axios interceptor / Retrofit authenticator
   intercepts 401, calls /api/auth/token/refresh, retries original request
```

### Rate Limiting

| Endpoint | Limit | Storage |
|---|---|---|
| OTP send | 3 per 10 min per mobile | In-memory (→ Redis in prod) |
| OTP attempts | 5 per OTP, then invalidated | Redis counter |
| Matchmaking requests | 10 outgoing per user per 24h | In-memory (→ Redis in prod) |
| Search | 60 per minute per user | In-memory (→ Redis in prod) |
| Chat messages | 60 per minute per connection | In-memory (→ Redis in prod) |

> Rate limit buckets are currently in-process (Bucket4j local). For multi-instance prod deployment, replace `RateLimitService.resolveBucket()` with a `LettuceBasedProxyManager` — call sites don't change.

---

## Database Schema

### users
```sql
id UUID PK
provider VARCHAR(20)             -- google | facebook
provider_id VARCHAR(255)
encrypted_email BYTEA            -- AES-256-GCM
email_hash VARCHAR(64) UNIQUE    -- SHA-256 for lookups
encrypted_mobile BYTEA
mobile_hash VARCHAR(64) UNIQUE
mobile_verified BOOL
email_verified BOOL
account_status VARCHAR(30)       -- pending_verification | active | suspended | deleted
consent_given_at TIMESTAMPTZ
data_deletion_requested_at TIMESTAMPTZ
```

### profiles
```sql
id UUID PK
user_id UUID FK → users
display_name, date_of_birth, gender
religion, caste, city, state, country
latitude DECIMAL(10,7), longitude DECIMAL(10,7)   -- PostGIS GIST index
bio TEXT
profile_complete BOOL
is_verified BOOL                  -- set by admin after lightweight review
private_data_visible BOOL         -- user consent to expose PII on accepted matches
encrypted_photo_url BYTEA
```

### user_conditions
```sql
id UUID PK
user_id UUID FK
condition_type VARCHAR(50)        -- hiv_positive | disability | other
encrypted_detail BYTEA
self_declared_at TIMESTAMPTZ      -- MVP: self-declaration only, no doc upload
verified BOOL                     -- admin-set
```

### matchmaking_requests
```sql
id UUID PK
sender_id UUID FK, receiver_id UUID FK
status VARCHAR(20)                -- pending | accepted | rejected | expired | withdrawn
snapshot_data JSONB               -- non-PII plaintext (always visible)
encrypted_pii_snapshot BYTEA      -- {email, mobile, photo_url} — conditionally decrypted
expires_at TIMESTAMPTZ            -- default NOW() + 7 days
UNIQUE(sender_id, receiver_id)
CHECK(sender_id <> receiver_id)
```

### connections
```sql
id UUID PK
user_id_a UUID, user_id_b UUID    -- canonical: user_id_a < user_id_b
request_id UUID FK
status VARCHAR(20)                -- active | blocked
CHECK(user_id_a < user_id_b)     -- prevents duplicate pairs
```

### messages
```sql
id UUID PK
connection_id UUID FK
sender_id UUID FK
encrypted_content BYTEA           -- AES key from connection_keys
message_type VARCHAR(20)          -- text | image
delivered_at TIMESTAMPTZ
read_at TIMESTAMPTZ
```

### connection_keys
```sql
connection_id UUID PK FK → connections
encrypted_key BYTEA               -- per-connection AES-256 key, encrypted with master key
```

### Key Indexes
```sql
idx_profiles_religion    ON profiles(religion)    WHERE profile_complete = TRUE
idx_profiles_caste       ON profiles(caste)       WHERE profile_complete = TRUE
idx_profiles_dob         ON profiles(date_of_birth)
idx_profiles_location    USING GIST(ST_MakePoint(longitude, latitude))
idx_matchmaking_receiver ON matchmaking_requests(receiver_id, status)
idx_messages_connection  ON messages(connection_id, created_at DESC)
```

---

## Module Structure

```
com.platform
├── config/
│   ├── SecurityConfig          OAuth2, JWT filter, CORS, HSTS, CSP
│   ├── WebSocketConfig         STOMP endpoint, JWT ChannelInterceptor
│   ├── WebConfig               AuthenticationPrincipalArgumentResolver
│   └── RedisConfig             StringRedisTemplate bean
│
├── common/
│   ├── aws/
│   │   ├── S3Service           presigned PUT URL generation, old object cleanup
│   │   └── SesService          AWS SES email OTP delivery
│   ├── encryption/
│   │   ├── EncryptionService   AES-256-GCM encrypt/decrypt, connection key generation
│   │   └── EncryptionException
│   └── exception/
│       ├── GlobalExceptionHandler   RFC 9457 ProblemDetail responses
│       └── PlatformException        typed HTTP status exceptions
│
├── auth/
│   ├── controller/
│   │   ├── OAuthController     POST /api/auth/oauth/callback/{provider}
│   │   ├── OtpController       POST /api/auth/otp/send|verify
│   │   └── TokenController     POST /api/auth/token/refresh, /api/auth/logout
│   ├── service/
│   │   ├── OAuthService        user create/fetch, trigger OTP
│   │   ├── OtpService          generate, store hash, verify, activate account
│   │   ├── TokenService        JWT issuance (RS256), refresh rotation, revocation
│   │   ├── SmsService          Twilio SMS wrapper
│   │   └── RateLimitService    Bucket4j per-key buckets (ConcurrentHashMap)
│   ├── entity/   User, RefreshToken
│   ├── repository/ UserRepository, RefreshTokenRepository
│   ├── security/
│   │   ├── JwtAuthFilter           OncePerRequestFilter for REST
│   │   └── WebSocketAuthInterceptor STOMP CONNECT auth
│   └── dto/  TokenPair, OAuthUserInfo
│
├── profile/
│   ├── controller/ ProfileController
│   │   ├── GET/PUT  /api/profile/me
│   │   ├── GET      /api/profile/{targetUserId}   (public view, no PII)
│   │   ├── POST     /api/profile/photo            (presigned S3 PUT URL)
│   │   ├── POST     /api/profile/photo/confirm    (confirm S3 upload)
│   │   └── PUT      /api/profile/privacy          (toggle private_data_visible)
│   ├── service/
│   │   └── ProfileService  createOrUpdate (completeness gate), getPublicProfile,
│   │                       generatePhotoUploadUrl, confirmPhotoUpload, saveConditions
│   ├── entity/
│   │   ├── Profile         completeness: displayName+dob+gender+city+state required
│   │   └── UserCondition   hiv_positive | disability | other; delete-then-insert pattern
│   └── repository/ ProfileRepository (JpaSpecificationExecutor), UserConditionRepository
│
├── search/
│   ├── controller/ SearchController
│   │   └── GET /api/search/profiles  (cursor-paginated, auth required)
│   ├── service/
│   │   └── ProfileSearchService  fetches pageSize+1 for hasMore, batch-loads conditions,
│   │                             haversine display distance, excludes own profile
│   ├── specification/
│   │   └── ProfileSpecification  JPA Criteria API + PostGIS ST_DWithin for radius,
│   │                             age→DOB range, keyset cursor predicate
│   └── dto/
│       ├── SearchRequest   gender, religion, caste, minAge/maxAge, radiusKm, lat/lon
│       ├── SearchResponse  results + nextCursor + hasMore
│       └── SearchCursor    base64 URL-safe opaque cursor: profileId|createdAt
│
└── matchmaking/
    ├── controller/ MatchmakingController
    │   ├── POST   /api/matchmaking/request
    │   ├── GET    /api/matchmaking/inbox     (pending received, paginated)
    │   ├── GET    /api/matchmaking/sent      (sent excluding withdrawn, paginated)
    │   ├── PATCH  /api/matchmaking/{id}/accept
    │   ├── PATCH  /api/matchmaking/{id}/reject
    │   ├── DELETE /api/matchmaking/{id}      (withdraw)
    │   └── GET    /api/matchmaking/connections
    ├── service/
    │   ├── MatchmakingService   sendRequest (snapshot + encrypted PII), accept/reject/withdraw,
    │   │                        createConnection (canonical UUID ordering), inbox/sent/connections
    │   └── PiiAccessService     conditional decrypt gate: accepted + receiver.verified
    │                            + sender.privateDataVisible → returns PiiData or null
    ├── scheduler/
    │   └── RequestExpiryScheduler  @Scheduled PT1H bulk UPDATE pending→expired
    ├── entity/
    │   ├── MatchmakingRequest  JSONB snapshotData, BYTEA encryptedPiiSnapshot, isExpired()
    │   └── Connection          canonical userA<userB, otherUser(myId) helper
    └── repository/
        ├── MatchmakingRequestRepository  expirePendingRequests (@Modifying bulk UPDATE),
        │                                 existsBySenderIdAndReceiverIdAndStatusIn, inbox/sent pages
        └── ConnectionRepository          findActiveConnectionsForUser, findBetweenUsers
```

Sprints 5–8 will add: `chat/`, `notification/`, `admin/` packages.

---

## Real-time Architecture

### Chat (STOMP over WebSocket)
```
Android / React client
  CONNECT  (JWT in Authorization header)
  SUBSCRIBE /user/queue/messages
  SEND      /app/chat.send  {connectionId, content}
        │
        ▼
  WebSocketAuthInterceptor validates JWT on CONNECT
  ChatWebSocketController (@MessageMapping "/chat.send")
    → validates connection membership
    → encrypts content with connection AES key
    → persists to messages table
    → MessageService.deliverToRecipient()
        → SimpMessagingTemplate.convertAndSendToUser()
        → if recipient offline → FCM push notification
```

### Notifications (SSE)
```
GET /api/notifications/stream   (long-lived HTTP connection)
  → SseEmitterService holds per-user SseEmitter
  → matchmaking events pushed as SSE events
  → client auto-reconnects on disconnect
```

---

## Infrastructure

| Component | Dev | Prod |
|---|---|---|
| App | `./mvnw spring-boot:run` | ECS Fargate (2 tasks, zero-downtime) |
| Database | Docker PostGIS | RDS PostgreSQL 16 Multi-AZ |
| Cache | Docker Redis | ElastiCache Redis |
| Storage | S3 (presigned upload) | S3 + CloudFront |
| SMS | Twilio test creds | Twilio + DLT |
| Secrets | `.env` file | AWS Secrets Manager |

### CI/CD (GitHub Actions)

```
PR pushed / merge to main
  └─► ci.yml: ./mvnw test (Postgres + Redis service containers)
              OWASP dependency-check (on main only)

Production deploy (manual trigger, approval gate)
  └─► deploy-prod.yml: enter git SHA + type DEPLOY
      GitHub Environment "production" reviewer approves
      Build JAR → Docker image → push to ECR
      ECS rolling deploy (2 tasks, 50% min healthy)
      Health check /actuator/health
```

---

## GDPR / Privacy Rights

| Right | Implementation |
|---|---|
| Data export | `GET /api/user/data-export` — collects all non-encrypted fields + decrypted PII for the requesting user |
| Account deletion | `DELETE /api/user/account` — sets `data_deletion_requested_at`; scheduled job zeros PII after 30-day grace period |
| PII visibility | `PUT /api/profile/privacy` — toggles `private_data_visible`; takes effect immediately on all accepted matches |
| Audit trail | `audit_log` table records every PII access event with actor, resource, and IP |

---

## Security Checklist (Sprint 7)

- [ ] IDOR audit — every endpoint validates resource ownership against authenticated user ID
- [ ] HSTS + CSP headers (already in `SecurityConfig`)
- [ ] Android certificate pinning
- [ ] OWASP Dependency-Check in CI
- [ ] k6 load tests — search, matchmaking, WebSocket
- [ ] Structured logging — confirm no PII appears in any log line
- [ ] Refresh token rotation verified under concurrent requests
