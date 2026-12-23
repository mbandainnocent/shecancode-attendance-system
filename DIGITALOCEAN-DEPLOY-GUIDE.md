# DigitalOcean deployment guide: Attendance + Stipend backends

How to run both Spring Boot (Java 21) services on **DigitalOcean App Platform**. Each one
builds from its repository's `main` with the repo's own `Dockerfile`, and redeploys itself
on every push.

| Repository | Service | Port | Health check |
|---|---|---|---|
| `mbandainnocent/shecancode-attendance-system` | attendance | 8081 | `/actuator/health` |
| `mbandainnocent/Stipend-Service` | stipend | 8080 | `/actuator/health` |

Work through the steps in order, and check each one before you move on.

---

## 0. The layout, and why Kafka runs on a Droplet

```
                 Internet (HTTPS)
                    │          │
          ┌─────────▼──┐   ┌───▼─────────┐     App Platform, region fra
          │ attendance │   │   stipend   │     (VPC access enabled)
          └──┬──────┬──┘   └──┬──────┬───┘
             │      │  Kafka  │      │
             │      └────┬────┘      │         private network (VPC, fra1)
             │   ┌───────▼───────┐   │
             │   │ Kafka Droplet │   │         Droplet, no public Kafka port
             │   └───────────────┘   │
       ┌─────▼───────────────────────▼─────┐
       │ Managed PostgreSQL cluster        │   two databases: attendance, stipend
       └───────────────────────────────────┘
```

- **App Platform has no persistent disk**, so Kafka cannot run there: a redeploy would
  delete all its data.
- **DigitalOcean Managed Kafka does not work with the code as it is.** It only accepts
  SASL_SSL connections. Stipend's registration consumer
  (`src/main/java/com/stipend/service/kafka/config/KafkaConsumerConfig.java`) builds its own
  Kafka client from the broker address alone, so the SASL/SSL settings never reach it, and
  student registrations would not arrive. Managed Kafka also starts at about $147 a month for
  three nodes. If you want it later, first change that factory to start from
  `kafkaProperties.buildConsumerProperties(null)`, then see Appendix B.
- So Kafka runs on **one small Droplet** with the same `apache/kafka:3.9.1` image and
  single-node KRaft setup the repos' `docker-compose.yaml` already uses. Both apps reach it
  over the private network only.

Pick **one region** for everything. This guide uses **Frankfurt**, which is `fra` for App
Platform and `fra1` for the Droplet and the database. Amsterdam (`ams` and `ams3`) works too.
An app can only join a VPC in its region's one datacenter, so the Droplet and the database
must be in that same datacenter.

## 1. Before you start

Have these ready. Never commit them to Git:

| Value | Where it comes from |
|---|---|
| `APP_JWT_SECRET` | Generate it once: `openssl rand -base64 64`. **Both apps must use the same value.** Attendance signs tokens with it and stipend checks them. |
| `BREVO_API_KEY`, `MAIL_FROM` | Brevo account. `MAIL_FROM` must be a sender verified in Brevo. |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | Cloudinary account (profile pictures). |
| `FRONTEND_URL` | Public URL of the frontend, without a trailing slash (used in email links). |
| Allowed browser origins | The frontend origins that call the APIs, e.g. `https://app.igirerwanda.org` |

You also need DigitalOcean's GitHub app to have access to both repositories:
GitHub → Settings → Applications → DigitalOcean → Repository access.

## 2. Managed PostgreSQL (one cluster, two databases)

1. **Create → Databases → PostgreSQL** (version 15 or newer). Choose datacenter `fra1` and
   the default VPC in `fra1`, and name it `shecancode-pg`. The smallest plan (1 GB) is enough
   to start.
2. When it is running, open **Users & Databases**:
   - Add the databases `attendance` and `stipend`.
   - Add the users `attendance` and `stipend`.
3. Each user has to own its database. In the cluster's console (or `psql` as `doadmin`):
   ```sql
   ALTER DATABASE attendance OWNER TO attendance;
   ALTER DATABASE stipend    OWNER TO stipend;
   ```
4. **Settings → Trusted sources:** leave this empty for now. Step 5 adds the two apps,
   which then become the only clients allowed.

The two services must keep **separate databases**. They have different schemas, and
attendance's first boot drops and recreates the tables in its own database.

## 3. Kafka Droplet

1. **Create → Droplets**: datacenter `fra1`, the **same default VPC** as the database,
   Ubuntu 24.04, **2 GB RAM** (Basic). Use an SSH key, not a password. Name it `shecancode-kafka`.
2. Note its **private IP** (Droplet → Networking → Private IP, e.g. `10.114.0.2`) and the
   VPC's IP range (Networking → VPC, e.g. `10.114.0.0/20`).
3. **Networking → Firewalls → Create Firewall** named `kafka`, applied to this Droplet:
   - Inbound **SSH 22**: your own IP only.
   - Inbound **TCP 9092**: the VPC IP range only (e.g. `10.114.0.0/20`).
   - Nothing else inbound. **Never open 9092 to the internet**, because Kafka here has no
     password.
4. SSH in and install Docker:
   ```bash
   curl -fsSL https://get.docker.com | sh
   mkdir -p ~/kafka && cd ~/kafka
   ```
5. Create `~/kafka/docker-compose.yml`, replacing `10.114.0.2` with **your** private IP:
   ```yaml
   services:
     kafka:
       image: apache/kafka:3.9.1
       restart: unless-stopped
       ports:
         - "10.114.0.2:9092:9092"     # bound to the private IP only
       environment:
         KAFKA_NODE_ID: 1
         KAFKA_PROCESS_ROLES: broker,controller
         KAFKA_LISTENERS: PLAINTEXT://0.0.0.0:9092,CONTROLLER://localhost:9093
         KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://10.114.0.2:9092
         KAFKA_CONTROLLER_LISTENER_NAMES: CONTROLLER
         KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT
         KAFKA_CONTROLLER_QUORUM_VOTERS: 1@localhost:9093
         KAFKA_INTER_BROKER_LISTENER_NAME: PLAINTEXT
         KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
         KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 1
         KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 1
         KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS: 0
         KAFKA_LOG_DIRS: /var/lib/kafka/data
         KAFKA_HEAP_OPTS: "-Xms256m -Xmx512m"
       volumes:
         - kafka-data:/var/lib/kafka/data
   volumes:
     kafka-data:
   ```
6. Start it and check:
   ```bash
   docker compose up -d
   docker compose logs kafka | grep -m1 "Kafka Server started"
   ```
   Don't continue until that line appears.

Attendance creates its topics itself at startup, with 3 partitions each:
`student-registration-events`, `attendance-events`, `student-status-events` and the
alert topic. That is why attendance must be deployed **before** stipend (step 6).

Optional: turn on **weekly backups** for the Droplet (Droplet → Backups). The data that
matters lives in PostgreSQL, and attendance re-sends its events through its outbox, but a
backup saves you from setting up the Droplet again.

## 4. Two App Platform apps

Use one app per service. Each gets its own `*.ondigitalocean.app` URL and redeploys
independently. Both apps use the same steps:

1. **Create → App Platform → GitHub**, select the repository, branch `main`, and tick
   **Autodeploy**. This is only for the first deploy. Once Jenkins is set up (section 11),
   its first deploy switches the app over to the image Jenkins tested, and autodeploy from
   GitHub stops.
2. App Platform detects the `Dockerfile`. Make sure the resource type is **Web Service**
   and not Static Site or Worker.
3. **Region:** Frankfurt (`fra`). **Instance size:** at least **1 GB RAM**
   (`apps-s-1vcpu-1gb`), because 512 MB is too little for these Java services. One
   instance each.
4. Set the port and health check as in the table at the top. Under
   **Settings → (component) → Health Checks** use path `/actuator/health`, **initial
   delay 90 s** (attendance takes about a minute to start) and failure threshold 9.
5. **Do not deploy yet.** Set the environment variables in step 5 first, and enable VPC
   in step 4a.

If you prefer `doctl`, the full app specs are in **Appendix A**. Run
`doctl apps create --spec attendance.app.yaml`, then do the same for stipend.

### 4a. Connect each app to the VPC (required for Kafka)

On each app: **Settings → Networking → VPC** → choose the `fra1` default VPC (the one
holding the Kafka Droplet) → **Save**. The app redeploys.

If the Droplet is in a different VPC, create a **VPC peering** between the two networks
(Networking → VPC → Peering), then run `sudo systemctl restart systemd-networkd` on the
Droplet.

## 5. Environment variables

Set these per component under **Settings → (component) → Environment Variables**. Mark every
secret as **Encrypt**. The `${attendance-db.…}` and `${stipend-db.…}` values are App
Platform bindable variables. They only work after the database is **attached** to the app
(**Create → Create/Attach Database → Previously created → shecancode-pg**, database and user
`attendance`, or `stipend` for the stipend app). Attaching also adds the app to the cluster's
trusted sources.

### attendance

```
PORT=8081
SPRING_DATASOURCE_URL=jdbc:postgresql://${attendance-db.HOSTNAME}:${attendance-db.PORT}/${attendance-db.DATABASE}?sslmode=require
SPRING_DATASOURCE_USERNAME=${attendance-db.USERNAME}
SPRING_DATASOURCE_PASSWORD=${attendance-db.PASSWORD}
SPRING_KAFKA_BOOTSTRAP_SERVERS=10.114.0.2:9092
SQL_INIT_MODE=always
APP_JWT_SECRET=<secret, same as stipend>
FRONTEND_URL=<https://your-frontend, no trailing slash>
APP_CORS_ALLOWED_ORIGINS=<https://your-frontend>
BREVO_API_KEY=<secret>
MAIL_FROM=<verified sender, e.g. no-reply@igirerwanda.org>
MAIL_FROM_NAME=SheCanCODE
CLOUDINARY_CLOUD_NAME=<value>
CLOUDINARY_API_KEY=<secret>
CLOUDINARY_API_SECRET=<secret>
ATTENDANCE_TIMEZONE=Africa/Kigali
JAVA_OPTS=-XX:MaxRAMPercentage=75.0 -XX:+UseSerialGC
SPRING_JPA_SHOW_SQL=false
LOGGING_LEVEL_ORG_HIBERNATE_SQL=INFO
LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_KAFKA=INFO
```

- `SPRING_KAFKA_BOOTSTRAP_SERVERS` is the **Droplet's private IP** from step 3.
- `SQL_INIT_MODE=always` drops and recreates every table, then seeds demo accounts. It is
  for the **first boot on an empty database only**. Step 6 sets it to `never`. If you are
  bringing over existing data (step 8), use `never` from the start.
- `APP_AUTH_REFRESH_COOKIE_SAME_SITE` defaults to `Strict`. That works only when the
  frontend and API are sibling subdomains of one site (e.g. `app.igirerwanda.org` and
  `api.igirerwanda.org`, see step 7). On the bare `*.ondigitalocean.app` URL the frontend
  is a different site, so set `APP_AUTH_REFRESH_COOKIE_SAME_SITE=None` until custom domains
  are in place.

### stipend

```
PORT=8080
SPRING_DATASOURCE_URL=jdbc:postgresql://${stipend-db.HOSTNAME}:${stipend-db.PORT}/${stipend-db.DATABASE}?sslmode=require
SPRING_DATASOURCE_USERNAME=${stipend-db.USERNAME}
SPRING_DATASOURCE_PASSWORD=${stipend-db.PASSWORD}
SPRING_KAFKA_BOOTSTRAP_SERVERS=10.114.0.2:9092
SPRING_PROFILES_ACTIVE=prod
APP_JWT_SECRET=<secret, same as attendance>
APP_SECURITY_FINANCE_ROLES=ADMIN,FINANCE
APP_CORS_ALLOWED_ORIGINS=<https://your-frontend>
JAVA_OPTS=-XX:MaxRAMPercentage=75.0 -XX:+UseSerialGC
```

- **Never set `SPRING_PROFILES_ACTIVE=dev`.** It turns on a test-only endpoint that
  recalculates stipends by hand (`DevelopmentStipendCalculationController`).
- Stipend creates its tables itself on an empty database (Hibernate `ddl-auto=update`),
  so no migration is needed. Stipends are calculated by the nightly job at 02:00.

## 6. Deploy, in this order

1. **Deploy attendance.** Wait until it's **Healthy**, then open
   `https://<attendance URL>/actuator/health` and expect `{"status":"UP"}`.
2. **Set `SQL_INIT_MODE=never` on attendance straight away** and save, so it redeploys.
   This is mandatory: with `always`, the next restart wipes all data.
3. **Lock down the demo accounts.** The first boot created `admin@shecancode.org`,
   `trainer1@shecancode.org`, `finance1@shecancode.org` and `existing@example.com`, all with
   a password that is **public in the repository**.
   - Generate a bcrypt hash of your new admin password on your own computer:
     `htpasswd -nbBC 10 "" 'NEW_PASSWORD' | tr -d ':\n'`
   - Then run this in the database console (database `attendance`):
     ```sql
     UPDATE app_user SET password = '<bcrypt hash>' WHERE username = 'admin@shecancode.org';
     UPDATE app_user SET enabled = false
       WHERE username IN ('trainer1@shecancode.org','finance1@shecancode.org','existing@example.com');
     ```
4. **Deploy stipend.** Wait until it's healthy. Its logs should show partitions assigned to
   `stipend-service-registration-group`, `stipend-service-attendance-group` and
   `stipend-service-student-status-group`.

## 7. Custom domains (recommended)

On each app: **Settings → Domains → Add Domain**, e.g. `attendance-api.igirerwanda.org` and
`stipend-api.igirerwanda.org`. Then add the CNAME records it shows at your DNS provider.
DigitalOcean issues the HTTPS certificates itself.

Once the frontend is on the same site (e.g. `app.igirerwanda.org`):
- set `FRONTEND_URL` and `APP_CORS_ALLOWED_ORIGINS` to it,
- remove `APP_AUTH_REFRESH_COOKIE_SAME_SITE=None` if you set it (`Strict` is safer),
- optionally set `APP_AUTH_REFRESH_COOKIE_DOMAIN=.igirerwanda.org`.

## 8. Bringing over existing data (only if you have a live database elsewhere)

Skip this for a fresh start.

1. Put the old system in maintenance mode, so nothing is written while you copy.
2. Copy each database (run on your own computer, `pg_dump`/`pg_restore` 15 or newer):
   ```bash
   pg_dump -Fc --no-owner --no-acl "$OLD_ATTENDANCE_URL" > attendance.dump
   pg_restore --no-owner --role=attendance -d "$DO_ATTENDANCE_URL" attendance.dump
   pg_dump -Fc --no-owner --no-acl "$OLD_STIPEND_URL" > stipend.dump
   pg_restore --no-owner --role=stipend -d "$DO_STIPEND_URL" stipend.dump
   ```
   The DigitalOcean connection strings are on the cluster's **Overview → Connection details**
   (user `doadmin`, with `sslmode=require`). For this step, add your own IP to **Trusted
   sources**, and remove it afterwards.
3. Set `SQL_INIT_MODE=never` on attendance **before** its first deploy.
4. If the old databases predate the group-move release (PRs #12 and #34), run the
   migrations in this order:
   1. stipend `src/main/resources/db/manual-migrations/009_student_group_moves.sql` on the
      stipend database,
   2. deploy both apps,
   3. attendance `src/main/resources/db/manual-migrations/005_group_moves_terms_and_names.sql`
      on the attendance database,
   4. as an admin, call `POST https://<attendance URL>/api/v1/admin/stipend-sync/students`,
      then recalculate any month that has not been approved yet.

## 9. Final checks

- [ ] `https://<attendance URL>/actuator/health` returns `{"status":"UP"}`
- [ ] `https://<stipend URL>/actuator/health` returns `{"status":"UP"}`
- [ ] `https://<attendance URL>/swagger-ui/index.html` and the stipend one both load
- [ ] `GET https://<stipend URL>/api/v1/stipends` **without** a token returns **401**
- [ ] Log in via attendance (`POST /api/v1/auth/login`, admin and the new password), then call
      stipend `GET /api/v1/stipends` with `Authorization: Bearer <accessToken>`. It should
      return **200**. A 401 here means the two `APP_JWT_SECRET` values differ.
- [ ] Register a test student in attendance. Within a few seconds they appear in stipend
      (this proves Kafka works end to end).
- [ ] Attendance has `SQL_INIT_MODE=never`, and stipend does not use the `dev` profile.
- [ ] Kafka port 9092 is unreachable from the internet. From your own computer,
      `nc -zv <droplet public IP> 9092` must fail.
- [ ] The demo accounts are disabled and the admin password has been changed.

## 10. After go-live

- **Jenkins:** once section 11 is set up, Jenkins deploys `main`, and App Platform's own
  GitHub autodeploy is switched off by the first Jenkins deploy. The old AWS files
  (`deploy/deploy-remote.sh`, `deploy/docker-compose.prod.yml`) are no longer used by Jenkins.
- **Railway:** if the Railway services also deploy from `main`, stop them once
  DigitalOcean is live, so two copies don't consume the same Kafka events or send
  duplicate emails.
- **Database backups:** Managed PostgreSQL keeps daily backups for 7 days, restorable
  from the cluster's **Backups** tab.
- **Logs:** each app's **Runtime Logs** tab. Add log forwarding if you need longer
  retention.

## 11. Jenkins: test every change, deploy `main` to App Platform

Both repositories' `Jenkinsfile`s run the same checks as before: malware scan, tests, Docker
image build, then the smoke test (attendance) or the end-to-end test (stipend). After that,
`deploy/deploy-do.sh` does the deploy:

1. Pushes **the image Jenkins just tested** to the DigitalOcean Container Registry as
   `registry.digitalocean.com/shecancode/shecancode-<service>:<first 12 characters of the commit>`.
2. Points the app's component at exactly that tag. The first time, this replaces the GitHub
   source, so App Platform no longer builds or deploys anything on its own.
3. Waits for App Platform. App Platform starts the new version beside the old one and only
   switches over when `/actuator/health` passes. **A failed deploy leaves the previous version
   running.**
4. Checks the public health URL, then deletes all but the newest 5 tags. The kept tags let you
   roll back in **App → Activity → Rollback**.

| Exit code | Shown as | Meaning |
|---|---|---|
| 0 | `deployed` | New version live and healthy |
| 3 | `the new version failed, the previous one is still live` | Read the deploy logs: `doctl apps logs <app-id> <component> --type deploy` |
| 4 | `DEPLOYED BUT NOT HEALTHY` | Live, but the public URL is not `UP`, or the deploy ran past 20 minutes. Look now. |
| 1 | `stopped before changing anything` | Push, token or spec problem. The live version is untouched. |

### 11.1 Once in DigitalOcean

1. **Container Registry → Create**: name `shecancode`, same region (Frankfurt). The **Basic**
   plan is enough: each image is around 150 MB, and 5 are kept per service. Open
   **Settings → Garbage collection** and schedule it weekly, so deleted tags free their space.
2. **Integrate the registry with App Platform** (Registry → Settings → *DigitalOcean
   Kubernetes/App Platform integration*). Same-account registries usually work without this,
   so only do it if a deploy reports that it can't pull the image.
3. **API → Tokens → Generate New Token** named `jenkins`, with **custom scopes**: `app`
   (read, update) and `registry` (read, create, update, delete). Set it to expire, and put a
   reminder in your calendar to renew it.
4. Note both app IDs: `doctl apps list`, or the ID in each app's control-panel URL.

### 11.2 The Jenkins machine

It needs everything the tests already needed: Docker, JDK 21 at
`/usr/lib/jvm/temurin-21-jdk` (or change `JAVA_HOME` in both `Jenkinsfile`s), `git`, `curl`
and `python3`. It also needs **doctl**:

```bash
v=$(curl -fsSL https://api.github.com/repos/digitalocean/doctl/releases/latest | python3 -c 'import json,sys;print(json.load(sys.stdin)["tag_name"][1:])')
cd /tmp && curl -fsSLO "https://github.com/digitalocean/doctl/releases/download/v$v/doctl-$v-linux-amd64.tar.gz"
sudo tar -xzf "doctl-$v-linux-amd64.tar.gz" -C /usr/local/bin doctl && doctl version
```

doctl reads the
token from `DIGITALOCEAN_ACCESS_TOKEN`, which the pipeline sets, so do not run `doctl auth init`
on the Jenkins machine.

Plugins: **Pipeline**, **Pipeline: Multibranch**, **Git**, **Credentials Binding**,
**JUnit**, **Timestamper**, and optionally **Mailer**.

### 11.3 Credential and jobs

1. **Manage Jenkins → Credentials → Global → Add Credentials**: kind **Secret text**, the
   token from 11.1, ID **`do-api-token`** (exactly this, because both `Jenkinsfile`s look for it).
2. Create two **Multibranch Pipeline** jobs, one per repository, with **Build configuration:
   by Jenkinsfile**. Name them `shecancode-attendance` and `shecancode-stipend`.
3. Add a GitHub webhook in each repo (Settings → Webhooks →
   `https://<jenkins>/github-webhook/`, push events), or set the job to scan every few minutes.
4. Optional: the global property `NOTIFY_EMAIL` gets a mail whenever a build fails.

**Run attendance first.** Stipend's end-to-end test uses the attendance image
`shecancode-attendance:latest`, which the attendance job tags on every green `main` build.
On a new Jenkins machine, run the attendance job once (`DEPLOY_ENV = none` is fine) before
the first stipend build.

### 11.4 Switch deploying on

At the top of **both** `Jenkinsfile`s, fill in the `production` entry and push it to `main`:

```groovy
ENVIRONMENTS = [
  production: [
    branch         : 'main',
    appId          : '<app id from 11.1>',
    component      : 'attendance',            // or 'stipend': the service name in the app
    registry       : 'shecancode',
    repository     : 'shecancode-attendance', // or 'shecancode-stipend'
    tokenCredential: 'do-api-token',
    publicUrl      : 'https://attendance-api.igirerwanda.org/actuator/health',
  ],
]
```

While `appId` is empty, Jenkins tests and builds but never deploys. Pull requests are
never deployed. **Build with Parameters → `DEPLOY_ENV`** can also run a test-only build
(`none`) or deploy another branch by hand (`production`).

### 11.5 Deploy order when both services change

The same rule as section 8. If a stipend migration has to run before the attendance version
that needs it, run that migration, let the **stipend** job deploy first, and only then merge
the attendance change.

## Troubleshooting

| Symptom | Fix |
|---|---|
| Apps log `Connection to node -1 (/10.x.x.x:9092) could not be established` | The app's VPC access is not enabled (4a), it uses another VPC without peering, the firewall lacks the VPC range on 9092, or Kafka is down (`docker compose ps` on the Droplet). |
| Kafka connects, then fails with a hostname or `localhost` error | `KAFKA_ADVERTISED_LISTENERS` must be the Droplet's **private IP**, not `localhost`. Fix it, then run `docker compose up -d`. |
| Stipend sees no new students | Attendance must start first so it creates the topics with 3 partitions. Restart stipend after attendance is healthy. |
| `FATAL: no pg_hba.conf entry` / `connection timed out` to PostgreSQL | The app is not in the cluster's trusted sources: attach the database (step 5) or add the app under Trusted sources. Check that `?sslmode=require` is on the URL. |
| `permission denied for schema public` | The database owner wasn't changed (step 2.3). |
| Health check fails while logs show `Started …Application` | The port is wrong (attendance 8081, stipend 8080, and `PORT` must match `http_port`), or the initial delay is too short. Raise it to 120 s. |
| Container killed / `OutOfMemoryError` | Use the 1 GB instance size or larger. Keep `-XX:MaxRAMPercentage=75.0`. |
| Stipend returns 401 with a valid attendance token | The `APP_JWT_SECRET` values differ between the two apps. |
| Attendance fails at startup with Brevo or Cloudinary errors | One of those variables is empty. |
| Jenkins deploy exits 1 with `401`/`unable to authenticate` | The `do-api-token` credential is wrong or expired, or it lacks the `app`/`registry` scopes. |
| Deploy exits 3 with `failed to pull image` | The registry is in another account or isn't integrated with App Platform (11.1, step 2). |
| Every attendance record disappears after a redeploy | `SQL_INIT_MODE` was still `always`. Set it to `never` and restore from the cluster's Backups tab. |

---

## Appendix A: App specs (for `doctl apps create --spec`)

Secrets are left as `CHANGE_ME`. Set them in the control panel afterwards (as **Encrypt**)
instead of writing them into a file. VPC access (step 4a) is set in the control panel.

`attendance.app.yaml`

```yaml
name: shecancode-attendance
region: fra
services:
  - name: attendance
    github:
      repo: mbandainnocent/shecancode-attendance-system
      branch: main
      deploy_on_push: true
    dockerfile_path: Dockerfile
    http_port: 8081
    instance_size_slug: apps-s-1vcpu-1gb
    instance_count: 1
    health_check:
      http_path: /actuator/health
      initial_delay_seconds: 90
      period_seconds: 10
      timeout_seconds: 5
      failure_threshold: 9
    envs:
      - { key: PORT, value: "8081" }
      - { key: SPRING_DATASOURCE_URL, value: "jdbc:postgresql://${attendance-db.HOSTNAME}:${attendance-db.PORT}/${attendance-db.DATABASE}?sslmode=require" }
      - { key: SPRING_DATASOURCE_USERNAME, value: "${attendance-db.USERNAME}" }
      - { key: SPRING_DATASOURCE_PASSWORD, value: "${attendance-db.PASSWORD}" }
      - { key: SPRING_KAFKA_BOOTSTRAP_SERVERS, value: "10.114.0.2:9092" }
      - { key: SQL_INIT_MODE, value: "always" }        # set to never right after the first boot
      - { key: APP_JWT_SECRET, value: CHANGE_ME, type: SECRET }
      - { key: FRONTEND_URL, value: CHANGE_ME }
      - { key: APP_CORS_ALLOWED_ORIGINS, value: CHANGE_ME }
      - { key: BREVO_API_KEY, value: CHANGE_ME, type: SECRET }
      - { key: MAIL_FROM, value: no-reply@igirerwanda.org }
      - { key: MAIL_FROM_NAME, value: SheCanCODE }
      - { key: CLOUDINARY_CLOUD_NAME, value: CHANGE_ME }
      - { key: CLOUDINARY_API_KEY, value: CHANGE_ME, type: SECRET }
      - { key: CLOUDINARY_API_SECRET, value: CHANGE_ME, type: SECRET }
      - { key: ATTENDANCE_TIMEZONE, value: Africa/Kigali }
      - { key: JAVA_OPTS, value: "-XX:MaxRAMPercentage=75.0 -XX:+UseSerialGC" }
      - { key: SPRING_JPA_SHOW_SQL, value: "false" }
      - { key: LOGGING_LEVEL_ORG_HIBERNATE_SQL, value: INFO }
      - { key: LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_KAFKA, value: INFO }
databases:
  - name: attendance-db
    engine: PG
    production: true
    cluster_name: shecancode-pg
    db_name: attendance
    db_user: attendance
```

`stipend.app.yaml`

```yaml
name: shecancode-stipend
region: fra
services:
  - name: stipend
    github:
      repo: mbandainnocent/Stipend-Service
      branch: main
      deploy_on_push: true
    dockerfile_path: Dockerfile
    http_port: 8080
    instance_size_slug: apps-s-1vcpu-1gb
    instance_count: 1
    health_check:
      http_path: /actuator/health
      initial_delay_seconds: 60
      period_seconds: 10
      timeout_seconds: 5
      failure_threshold: 9
    envs:
      - { key: PORT, value: "8080" }
      - { key: SPRING_DATASOURCE_URL, value: "jdbc:postgresql://${stipend-db.HOSTNAME}:${stipend-db.PORT}/${stipend-db.DATABASE}?sslmode=require" }
      - { key: SPRING_DATASOURCE_USERNAME, value: "${stipend-db.USERNAME}" }
      - { key: SPRING_DATASOURCE_PASSWORD, value: "${stipend-db.PASSWORD}" }
      - { key: SPRING_KAFKA_BOOTSTRAP_SERVERS, value: "10.114.0.2:9092" }
      - { key: SPRING_PROFILES_ACTIVE, value: prod }
      - { key: APP_JWT_SECRET, value: CHANGE_ME, type: SECRET }
      - { key: APP_SECURITY_FINANCE_ROLES, value: "ADMIN,FINANCE" }
      - { key: APP_CORS_ALLOWED_ORIGINS, value: CHANGE_ME }
      - { key: JAVA_OPTS, value: "-XX:MaxRAMPercentage=75.0 -XX:+UseSerialGC" }
databases:
  - name: stipend-db
    engine: PG
    production: true
    cluster_name: shecancode-pg
    db_name: stipend
    db_user: stipend
```

## Appendix B: Switching to DigitalOcean Managed Kafka later

Only after stipend's `KafkaConsumerConfig` has been changed to start from
`kafkaProperties.buildConsumerProperties(null)` (see section 0). Then create the Kafka cluster
in `fra1`, create the four topics from step 3 with 3 partitions each, create one user with
access to them, and set on **both** apps:

```
SPRING_KAFKA_BOOTSTRAP_SERVERS=<host>:<SASL port from Connection details>
SPRING_KAFKA_SECURITY_PROTOCOL=SASL_SSL
SPRING_KAFKA_PROPERTIES_SASL_MECHANISM=SCRAM-SHA-256
SPRING_KAFKA_PROPERTIES_SASL_JAAS_CONFIG=org.apache.kafka.common.security.scram.ScramLoginModule required username="<user>" password="<password>";
SPRING_KAFKA_SSL_TRUST_STORE_TYPE=PEM
SPRING_KAFKA_SSL_TRUST_STORE_CERTIFICATES=<contents of the downloaded CA certificate>
```

Test this on a staging copy first. Once both apps read from the new cluster, the Droplet
can be deleted.

Sources:
[App Platform VPC](https://docs.digitalocean.com/products/app-platform/how-to/enable-vpc/),
[VPC peering](https://docs.digitalocean.com/products/networking/vpc/how-to/create-peering/),
[Managed Kafka: connecting](https://docs.digitalocean.com/products/databases/kafka/how-to/connect),
[Managed Kafka pricing](https://docs.digitalocean.com/products/databases/kafka/details/pricing/).
