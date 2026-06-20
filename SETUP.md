# Local Development Setup Guide

## Prerequisites

| Tool | Version | Install |
|---|---|---|
| Java | 17 | [SDKMAN](https://sdkman.io): `sdk install java 17.0.x-amzn` |
| Docker | 24+ | [Docker Desktop](https://www.docker.com/products/docker-desktop/) |
| Maven | via wrapper | `./mvnw` — no install needed |
| Git | any | system package manager |

> **Note:** Java 21 is listed in the plan but Java 17 is what's installed here (both are fully supported by Spring Boot 3.3). If you install Java 21 later, update `<java.version>21</java.version>` in `pom.xml`.

---

## Step 1 — Clone and enter the project

```bash
git clone <repo-url> matrimonial-backend
cd matrimonial-backend
```

---

## Step 2 — Start infrastructure

PostgreSQL 16 (with PostGIS) and Redis 7 run in Docker:

```bash
docker compose up -d
```

Verify they're healthy:

```bash
docker compose ps
# Both services should show "healthy"
```

To connect to the database directly:

```bash
docker exec -it matrimonial-postgres psql -U matrimonial -d matrimonial
```

---

## Step 3 — Generate RSA key pair for JWT

The app signs JWTs with RS256. Generate a dev key pair (never commit these):

```bash
openssl genrsa -out dev-private.pem 2048
openssl rsa -in dev-private.pem -pubout -out dev-public.pem
```

Read them into shell variables for use below:

```bash
export JWT_PRIVATE_KEY="$(cat dev-private.pem)"
export JWT_PUBLIC_KEY="$(cat dev-public.pem)"
```

---

## Step 4 — Set environment variables

Create a `.env` file in the project root (already gitignored):

```bash
cat > .env << 'EOF'
# Database (matches docker-compose defaults)
DB_USERNAME=matrimonial
DB_PASSWORD=matrimonial

# Redis (no password in dev)
REDIS_HOST=localhost
REDIS_PORT=6379
REDIS_PASSWORD=

# JWT — paste your PEM content here (keep newlines as \n or use multiline)
JWT_PRIVATE_KEY=<paste dev-private.pem content>
JWT_PUBLIC_KEY=<paste dev-public.pem content>

# Encryption — 32 bytes base64-encoded (dev value below is safe for local only)
ENCRYPTION_MASTER_KEY=dGVzdGtleXRlc3RrZXl0ZXN0a2V5dGVzdGtleTA=

# OAuth2 — create apps at console.developers.google.com and developers.facebook.com
GOOGLE_CLIENT_ID=your-google-client-id
GOOGLE_CLIENT_SECRET=your-google-client-secret
FACEBOOK_CLIENT_ID=your-facebook-client-id
FACEBOOK_CLIENT_SECRET=your-facebook-client-secret

# Twilio — create account at twilio.com, register DLT sender for India
TWILIO_ACCOUNT_SID=your-account-sid
TWILIO_AUTH_TOKEN=your-auth-token
TWILIO_FROM_NUMBER=+91XXXXXXXXXX
TWILIO_DLT_ENTITY_ID=your-dlt-entity-id

# AWS (only needed for S3 photo upload and SES email OTP)
AWS_ACCESS_KEY_ID=your-access-key
AWS_SECRET_ACCESS_KEY=your-secret-key
S3_BUCKET_NAME=matrimonial-dev-photos
SES_FROM_ADDRESS=noreply@yourdomain.com

# CORS
CORS_ALLOWED_ORIGINS=http://localhost:5173
EOF
```

Load them before running the app:

```bash
export $(grep -v '^#' .env | xargs)
```

> For **IntelliJ IDEA**: install the [EnvFile plugin](https://plugins.jetbrains.com/plugin/7861-envfile) and point it at `.env` in your run configuration.

---

## Step 5 — Run the application

```bash
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

The app starts on **http://localhost:8080**.

Health check:

```bash
curl http://localhost:8080/actuator/health
# {"status":"UP"}
```

---

## Step 6 — Run tests

Unit tests (no infrastructure required):

```bash
./mvnw test
```

---

## OAuth2 Setup (Google)

1. Go to [Google Cloud Console](https://console.cloud.google.com) → APIs & Services → Credentials
2. Create an OAuth 2.0 Client ID (Web application)
3. Add authorized redirect URI: `http://localhost:8080/api/auth/oauth/callback/google`
4. Copy Client ID and Secret into your `.env`

## OAuth2 Setup (Facebook)

1. Go to [Meta for Developers](https://developers.facebook.com) → Create App → Consumer
2. Add Facebook Login product
3. Add Valid OAuth Redirect URI: `http://localhost:8080/api/auth/oauth/callback/facebook`
4. Copy App ID and Secret into your `.env`

---

## Twilio DLT Setup (India)

Indian regulations require all SMS to go through a DLT-registered entity:

1. Register at [Twilio](https://www.twilio.com) and buy an Indian number
2. Register your entity on the DLT portal (Vodafone/Airtel/TRAI)
3. Register your SMS template (e.g. `Your matrimonial platform OTP is {#var#}. Valid for 10 minutes.`)
4. Set the approved template SID and sender ID in your `.env`

> During local dev you can skip DLT compliance by using a Twilio test credential — OTPs will be logged rather than sent.

---

## Generating a production-strength encryption key

```bash
# 32 random bytes, base64-encoded
openssl rand -base64 32
```

Store this in AWS Secrets Manager for staging/prod — never in `.env` or source code.

---

## Stopping infrastructure

```bash
docker compose down          # stop containers, keep volumes
docker compose down -v       # stop and wipe data
```

---

## Flyway migrations

Migrations run automatically on startup. To inspect migration state:

```bash
./mvnw flyway:info -Dflyway.url=jdbc:postgresql://localhost:5432/matrimonial \
  -Dflyway.user=matrimonial -Dflyway.password=matrimonial
```

New migrations go in `src/main/resources/db/migration/` as `V{n}__{description}.sql`.

---

## Common Issues

| Problem | Fix |
|---|---|
| `Connection refused` on port 5432 | Run `docker compose up -d` and wait for the health check |
| `ENCRYPTION_MASTER_KEY must be 256 bits` | Key must decode to exactly 32 bytes — re-run `openssl rand -base64 32` |
| JWT key errors on startup | PEM must include the header/footer lines; multiline env vars need quotes |
| `OTP send limit exceeded` in dev | Rate limit buckets are in-memory — restart the app to reset them |
| PostGIS extension missing | Use the `postgis/postgis:16-3.4` image from docker-compose, not plain postgres |
