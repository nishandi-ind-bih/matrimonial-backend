# Matrimonial Platform — Backend

Privacy-first matrimonial platform for people with specific health conditions and disabilities. Built with Spring Boot 3, PostgreSQL + PostGIS, Redis, and real-time chat over STOMP WebSocket.

---

## Features

- **OAuth2 PKCE** — Google and Facebook sign-in, no passwords stored
- **OTP verification** — mandatory Indian mobile (DLT-compliant via Twilio)
- **PII encryption** — AES-256-GCM at the application layer; email, mobile, and photos never stored in plaintext
- **Verified-only matchmaking** — only admin-verified users can send/receive requests
- **Conditional PII reveal** — contact details visible only on accepted matches when both parties opt in
- **Real-time chat** — STOMP over WebSocket with per-connection AES keys
- **GDPR-style rights** — data export and 30-day grace deletion
- **Rate limiting** — Bucket4j on OTP (3/10 min), matchmaking (10/day), search (60/min), chat (60/min)

---

## Tech Stack

| Layer | Choice |
|---|---|
| Language | Java 17 |
| Framework | Spring Boot 3.3 |
| Database | PostgreSQL 16 + PostGIS |
| Cache / Sessions | Redis 7 |
| Auth | OAuth2 PKCE (Google + Facebook) + OTP |
| Real-time | STOMP over WebSocket + SSE |
| Encryption | AES-256-GCM (application-level) |
| SMS | Twilio (DLT-registered for India) |
| Email | AWS SES |
| Storage | AWS S3 + CloudFront |
| Cloud | AWS ap-south-1 (Mumbai) |
| CI/CD | GitHub Actions → ECS Fargate |

---

## Project Structure

```
src/main/java/com/platform/
├── config/          SecurityConfig, WebSocketConfig, RedisConfig
├── common/
│   ├── encryption/  EncryptionService (AES-256-GCM)
│   └── exception/   GlobalExceptionHandler, PlatformException
├── auth/
│   ├── controller/  OAuthController, OtpController, TokenController
│   ├── service/     OAuthService, OtpService, TokenService, SmsService, RateLimitService
│   ├── entity/      User, RefreshToken
│   ├── repository/  UserRepository, RefreshTokenRepository
│   ├── security/    JwtAuthFilter, WebSocketAuthInterceptor
│   └── dto/         TokenPair, OAuthUserInfo
└── profile/
    ├── entity/      Profile
    └── repository/  ProfileRepository
src/main/resources/
├── application.yml
├── application-dev.yml
└── db/migration/
    └── V1__initial_schema.sql
```

---

## Quick Start

See [SETUP.md](SETUP.md) for full local development instructions.

```bash
# 1. Start infrastructure
docker compose up -d

# 2. Generate JWT keys
openssl genrsa -out dev-private.pem 2048
openssl rsa -in dev-private.pem -pubout -out dev-public.pem

# 3. Set environment variables (see SETUP.md)

# 4. Run the app
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

---

## API Overview

| Group | Base path |
|---|---|
| Auth | `/api/auth/` |
| Profile | `/api/profile/` |
| Matchmaking | `/api/matchmaking/` |
| Chat (REST) | `/api/chat/` |
| Chat (WebSocket) | `/ws/chat` (STOMP) |
| Search | `/api/search/` |
| Notifications | `/api/notifications/` |
| User account | `/api/user/` |

---

## Running Tests

```bash
./mvnw test
```

---

## Sprint Roadmap

| Sprint | Theme | Status |
|---|---|---|
| 1 | Foundation & Auth | ✅ Done |
| 2 | OTP + Profile Creation | — |
| 3 | Search & Discover | — |
| 4 | Matchmaking Core | — |
| 5 | Real-time Chat | — |
| 6 | Notifications + Privacy | — |
| 7 | Security Hardening | — |
| 8 | Deployment + Beta | — |

---

## Architecture

See [ARCHITECTURE.md](ARCHITECTURE.md) for system design, security model, and database schema.
