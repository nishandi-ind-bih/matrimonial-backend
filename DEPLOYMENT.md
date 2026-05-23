# Deployment Guide

Two deployment targets:

| Target | Profile | Infrastructure |
|---|---|---|
| **Dev** | `dev` | Local Docker containers |
| **Staging** | `prod` | AWS ECS Fargate (single task) |
| **Production** | `prod` | AWS ECS Fargate (2 tasks, Multi-AZ RDS) |

Both staging and prod use the same `prod` Spring profile. Environment differences are handled entirely through environment variables injected from AWS Secrets Manager.

---

## Dev — Local Docker

### Prerequisites

- Docker Desktop 24+
- Java 17 (via SDKMAN: `sdk install java 17.0.x-amzn`)
- See [SETUP.md](SETUP.md) for first-time RSA key generation and `.env` setup

### Start infrastructure

```bash
docker compose up -d
```

This starts:
- **PostgreSQL 16 + PostGIS** on `localhost:5432`
- **Redis 7** on `localhost:6379`

Flyway migrations run automatically on app startup.

### Run the app

```bash
# Load env vars from .env
export $(grep -v '^#' .env | xargs)

# Start with dev profile
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

App: http://localhost:8080  
Health: http://localhost:8080/actuator/health

### Run as Docker container locally

```bash
# Build image
docker build -t matrimonial-backend:local .

# Run with env file
docker run --rm \
  --env-file .env \
  -e SPRING_PROFILES_ACTIVE=dev \
  -e DB_HOST=host.docker.internal \
  -e REDIS_HOST=host.docker.internal \
  -p 8080:8080 \
  matrimonial-backend:local
```

### Teardown

```bash
docker compose down        # stop, keep data
docker compose down -v     # stop and wipe all volumes
```

---

## Production — AWS

### Architecture

```
Internet
    │
    ▼
Route 53 (api.yourdomain.com)
    │
    ▼
ACM Certificate (TLS termination)
    │
    ▼
Application Load Balancer
    │  (port 443 → target group port 8080)
    │  (WebSocket upgrade pass-through enabled)
    ▼
ECS Fargate Service
    ├── Task 1  (AZ ap-south-1a)
    └── Task 2  (AZ ap-south-1b)
         │
    ┌────┴─────┐
    ▼          ▼
RDS PostgreSQL 16    ElastiCache Redis
(Multi-AZ)           (in-transit TLS)
    │
    ▼
S3 + CloudFront (photos, static assets)
```

### One-time AWS setup

Complete these steps before the first deployment.

#### 1. ECR repository

```bash
aws ecr create-repository \
  --repository-name matrimonial-backend \
  --region ap-south-1 \
  --image-scanning-configuration scanOnPush=true
```

#### 2. Secrets Manager — store all secrets

Replace `<value>` with real values. Run once per environment (`prod` / `staging`).

```bash
ENV=prod   # or staging

# Database
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/DB_HOST     --secret-string "<rds-endpoint>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/DB_USERNAME --secret-string "<db-user>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/DB_PASSWORD --secret-string "<db-password>"

# Redis
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/REDIS_HOST     --secret-string "<elasticache-endpoint>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/REDIS_PASSWORD --secret-string "<redis-auth-token>"

# JWT — generate a fresh key pair for prod
openssl genrsa -out prod-private.pem 2048
openssl rsa -in prod-private.pem -pubout -out prod-public.pem

aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/JWT_PRIVATE_KEY \
  --secret-string "$(cat prod-private.pem)"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/JWT_PUBLIC_KEY \
  --secret-string "$(cat prod-public.pem)"

# Encryption master key — 32 random bytes
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/ENCRYPTION_MASTER_KEY \
  --secret-string "$(openssl rand -base64 32)"

# OAuth2
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/GOOGLE_CLIENT_ID     --secret-string "<value>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/GOOGLE_CLIENT_SECRET --secret-string "<value>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/FACEBOOK_CLIENT_ID     --secret-string "<value>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/FACEBOOK_CLIENT_SECRET --secret-string "<value>"

# Twilio
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/TWILIO_ACCOUNT_SID   --secret-string "<value>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/TWILIO_AUTH_TOKEN     --secret-string "<value>"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/TWILIO_FROM_NUMBER    --secret-string "+91XXXXXXXXXX"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/TWILIO_DLT_ENTITY_ID  --secret-string "<value>"

# App config
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/S3_BUCKET_NAME       --secret-string "matrimonial-$ENV-photos"
aws secretsmanager create-secret --region ap-south-1 \
  --name /matrimonial/$ENV/CORS_ALLOWED_ORIGINS --secret-string "https://yourdomain.com"
```

Delete the local PEM files after uploading:
```bash
rm prod-private.pem prod-public.pem
```

#### 3. IAM roles

**Execution role** (used by ECS agent to pull image + secrets):

```bash
aws iam create-role \
  --role-name matrimonial-ecs-execution-role \
  --assume-role-policy-document '{
    "Version":"2012-10-17",
    "Statement":[{"Effect":"Allow","Principal":{"Service":"ecs-tasks.amazonaws.com"},"Action":"sts:AssumeRole"}]
  }'

aws iam attach-role-policy \
  --role-name matrimonial-ecs-execution-role \
  --policy-arn arn:aws:iam::aws:policy/service-role/AmazonECSTaskExecutionRolePolicy

# Allow reading Secrets Manager
aws iam put-role-policy \
  --role-name matrimonial-ecs-execution-role \
  --policy-name SecretsManagerRead \
  --policy-document '{
    "Version":"2012-10-17",
    "Statement":[{
      "Effect":"Allow",
      "Action":["secretsmanager:GetSecretValue"],
      "Resource":"arn:aws:secretsmanager:ap-south-1:ACCOUNT_ID:secret:/matrimonial/*"
    }]
  }'
```

**Task role** (used by the app at runtime — S3, SES):

```bash
aws iam create-role \
  --role-name matrimonial-ecs-task-role \
  --assume-role-policy-document '{
    "Version":"2012-10-17",
    "Statement":[{"Effect":"Allow","Principal":{"Service":"ecs-tasks.amazonaws.com"},"Action":"sts:AssumeRole"}]
  }'

aws iam put-role-policy \
  --role-name matrimonial-ecs-task-role \
  --policy-name AppPermissions \
  --policy-document '{
    "Version":"2012-10-17",
    "Statement":[
      {
        "Effect":"Allow",
        "Action":["s3:PutObject","s3:GetObject","s3:DeleteObject"],
        "Resource":"arn:aws:s3:::matrimonial-prod-photos/*"
      },
      {
        "Effect":"Allow",
        "Action":["ses:SendEmail","ses:SendRawEmail"],
        "Resource":"*"
      }
    ]
  }'
```

#### 4. RDS PostgreSQL 16

```bash
# Subnet group (use your private subnet IDs)
aws rds create-db-subnet-group \
  --db-subnet-group-name matrimonial-subnet-group \
  --db-subnet-group-description "Matrimonial RDS subnets" \
  --subnet-ids subnet-XXXXXXXX subnet-YYYYYYYY

# Production instance (Multi-AZ)
aws rds create-db-instance \
  --db-instance-identifier matrimonial-prod \
  --db-instance-class db.t4g.medium \
  --engine postgres \
  --engine-version 16 \
  --allocated-storage 20 \
  --storage-type gp3 \
  --db-name matrimonial \
  --master-username matrimonial \
  --master-user-password "<generated-password>" \
  --multi-az \
  --no-publicly-accessible \
  --db-subnet-group-name matrimonial-subnet-group \
  --vpc-security-group-ids sg-XXXXXXXX \
  --backup-retention-period 7 \
  --deletion-protection \
  --region ap-south-1
```

Enable the PostGIS extension after the instance is ready:

```bash
psql -h <rds-endpoint> -U matrimonial -d matrimonial \
  -c "CREATE EXTENSION IF NOT EXISTS postgis;"
```

#### 5. ElastiCache Redis 7

```bash
aws elasticache create-replication-group \
  --replication-group-id matrimonial-prod \
  --replication-group-description "Matrimonial Redis" \
  --cache-node-type cache.t4g.small \
  --engine redis \
  --engine-version 7.0 \
  --num-cache-clusters 2 \
  --at-rest-encryption-enabled \
  --transit-encryption-enabled \
  --auth-token "<redis-auth-token>" \
  --cache-subnet-group-name matrimonial-subnet-group \
  --security-group-ids sg-XXXXXXXX \
  --region ap-south-1
```

#### 6. S3 bucket + CloudFront

```bash
# Bucket (block all public access — CloudFront OAC serves the files)
aws s3api create-bucket \
  --bucket matrimonial-prod-photos \
  --region ap-south-1 \
  --create-bucket-configuration LocationConstraint=ap-south-1

aws s3api put-public-access-block \
  --bucket matrimonial-prod-photos \
  --public-access-block-configuration \
    "BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true"
```

Create a CloudFront distribution with an Origin Access Control (OAC) pointing to this bucket via the AWS Console or CDK.

#### 7. CloudWatch log groups

```bash
aws logs create-log-group --log-group-name /ecs/matrimonial-backend-prod    --region ap-south-1
aws logs create-log-group --log-group-name /ecs/matrimonial-backend-staging --region ap-south-1
aws logs put-retention-policy --log-group-name /ecs/matrimonial-backend-prod    --retention-in-days 90
aws logs put-retention-policy --log-group-name /ecs/matrimonial-backend-staging --retention-in-days 14
```

#### 8. ECS cluster + service

```bash
# Cluster
aws ecs create-cluster --cluster-name matrimonial-prod --region ap-south-1

# Register task definition (update ACCOUNT_ID and IMAGE_TAG in the JSON first)
aws ecs register-task-definition \
  --cli-input-json file://infra/ecs/task-definition-prod.json

# Service (rolling deployment, 2 tasks, minimum 50% healthy during deploy)
aws ecs create-service \
  --cluster matrimonial-prod \
  --service-name matrimonial-backend-prod \
  --task-definition matrimonial-backend-prod \
  --desired-count 2 \
  --launch-type FARGATE \
  --deployment-configuration "minimumHealthyPercent=50,maximumPercent=200" \
  --network-configuration "awsvpcConfiguration={
    subnets=[subnet-XXXXXXXX,subnet-YYYYYYYY],
    securityGroups=[sg-XXXXXXXX],
    assignPublicIp=DISABLED
  }" \
  --load-balancers "targetGroupArn=arn:aws:elasticloadbalancing:...,containerName=matrimonial-backend,containerPort=8080" \
  --health-check-grace-period-seconds 60
```

#### 9. GitHub Actions secrets

Add these in your repository → Settings → Secrets and variables → Actions:

| Secret | Value |
|---|---|
| `AWS_ACCESS_KEY_ID` | IAM user key for CI/CD (deploy permissions only) |
| `AWS_SECRET_ACCESS_KEY` | IAM user secret |
| `DEV_JWT_PRIVATE_KEY` | Private key for test runner |
| `DEV_JWT_PUBLIC_KEY` | Public key for test runner |

Also set up **GitHub Environments** (`staging`, `production`) and add a required reviewer to the `production` environment for the manual approval gate.

---

## Deployment Flow

### Automatic: staging (every merge to `main`)

```
Push to main
    │
    ├─► CI workflow: tests pass
    │
    └─► deploy-staging workflow:
          Build JAR → Docker image → push to ECR
          Download current ECS task def
          Update image tag
          Deploy to ECS staging (waits for stability)
          Smoke test /actuator/health
```

### Manual: production

1. Identify the git SHA of the staging-tested image from the staging deploy run
2. Go to **Actions → Deploy — Production → Run workflow**
3. Enter the git SHA as `image_tag`
4. Type `DEPLOY` in the confirm field
5. GitHub environment protection will ask a reviewer to approve
6. After approval: ECS rolling deploy runs (2 tasks, 50% minimum healthy)

```bash
# Equivalent CLI trigger
gh workflow run deploy-prod.yml \
  -f image_tag=<git-sha> \
  -f confirm=DEPLOY
```

---

## Rollback

### ECS rollback (fastest — previous task definition)

```bash
# List recent task definition revisions
aws ecs list-task-definitions \
  --family-prefix matrimonial-backend-prod \
  --sort DESC \
  --region ap-south-1

# Update service to a previous revision
aws ecs update-service \
  --cluster matrimonial-prod \
  --service matrimonial-backend-prod \
  --task-definition matrimonial-backend-prod:<PREVIOUS_REVISION> \
  --region ap-south-1
```

### Database rollback (Flyway)

Flyway only supports forward migrations at MVP. To undo a migration:

1. Write a new `V{n+1}__rollback_description.sql` migration that reverses the change
2. Deploy the new migration via normal deploy flow

> Never delete or edit a migration file that has already been applied to any environment.

---

## Monitoring

| What | Where |
|---|---|
| Application logs | CloudWatch Logs → `/ecs/matrimonial-backend-prod` |
| ECS service health | ECS Console → Service → Tasks tab |
| RDS metrics | CloudWatch → RDS → `matrimonial-prod` |
| ALB metrics | CloudWatch → ApplicationELB |
| Container health | ALB target group → Targets tab |

### Useful log queries (CloudWatch Logs Insights)

```
# All ERROR logs in the last hour
fields @timestamp, message
| filter level = "ERROR"
| sort @timestamp desc
| limit 50

# Auth failures
fields @timestamp, message
| filter message like /authentication/
| sort @timestamp desc
| limit 50
```

### Health endpoint

```bash
# Staging
curl https://api-staging.yourdomain.com/actuator/health

# Production
curl https://api.yourdomain.com/actuator/health
```

---

## Profile Summary

| Setting | `dev` | `prod` |
|---|---|---|
| Log level | DEBUG | INFO |
| Log format | Plain text | Structured JSON |
| SQL logging | Off | Off |
| Actuator | All endpoints, port 8080 | health/info/metrics only, port 8081 |
| Datasource pool | 10 max | 20 max |
| Redis TLS | Off | On |
| Graceful shutdown | — | 30s timeout |
| Secrets source | `.env` file | AWS Secrets Manager |
| Rate limit buckets | In-memory | In-memory (→ Redis in future sprint) |
