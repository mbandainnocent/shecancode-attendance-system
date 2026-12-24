# Deploying on Railway

All services live in **one Railway project** so they share its private network.
This repo owns the shared Kafka broker; the Stipend Service (separate repo, see its
`RAILWAY.md`) is deployed into the same project afterwards.

| Railway service | Source | Private address |
|---|---|---|
| `kafka` | Docker image `apache/kafka:3.9.1` | `kafka.railway.internal:9092` |
| `AttendanceDB` | Railway PostgreSQL | — |
| `attendance` | this GitHub repo (`railway.json` → Dockerfile) | — |

Service names matter: `kafka` gives the hostname `kafka.railway.internal`, and the
`${{AttendanceDB.…}}` references below assume that database name. Rename a service
in its **Settings** if Railway gives it a different name.

## 1. Kafka (single-node, KRaft – no ZooKeeper)

1. **New → Docker Image** → `apache/kafka:3.9.1`. Name the service `kafka`.
2. **Settings → Volumes**: attach a volume at `/var/lib/kafka/data` (otherwise every
   redeploy loses all topics and unconsumed events).
3. **Variables → Raw Editor**, paste:

   ```
   KAFKA_NODE_ID=1
   KAFKA_PROCESS_ROLES=broker,controller
   KAFKA_LISTENERS=PLAINTEXT://:9092,CONTROLLER://:9093
   KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://kafka.railway.internal:9092
   KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER
   KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT
   KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093
   KAFKA_INTER_BROKER_LISTENER_NAME=PLAINTEXT
   KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1
   KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR=1
   KAFKA_TRANSACTION_STATE_LOG_MIN_ISR=1
   KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS=0
   KAFKA_LOG_DIRS=/var/lib/kafka/data
   KAFKA_HEAP_OPTS=-Xms256m -Xmx512m
   CLUSTER_ID=RtNYZcEmToSB364zDrp-pQ
   RAILWAY_RUN_UID=0
   ```

   - `RAILWAY_RUN_UID=0` is required: the image runs as a non-root user that cannot
     write to Railway's root-owned volume.
   - Keep `CLUSTER_ID` fixed forever; changing it makes the broker refuse its own data.
4. **Do not** add a public domain or TCP proxy. Kafka here has no authentication and
   must only be reachable over the private network.

## 2. Attendance database

**New → Database → PostgreSQL**, rename it `AttendanceDB`.

## 3. Attendance app

1. **New → GitHub Repo** → this repository. `railway.json` makes Railway build the
   `Dockerfile` and health-check `/actuator/health`.
2. **Variables → Raw Editor**:

   ```
   SPRING_DATASOURCE_URL=jdbc:postgresql://${{AttendanceDB.PGHOST}}:${{AttendanceDB.PGPORT}}/${{AttendanceDB.PGDATABASE}}
   SPRING_DATASOURCE_USERNAME=${{AttendanceDB.PGUSER}}
   SPRING_DATASOURCE_PASSWORD=${{AttendanceDB.PGPASSWORD}}
   SPRING_KAFKA_BOOTSTRAP_SERVERS=kafka.railway.internal:9092
   APP_JWT_SECRET=<output of: openssl rand -base64 64>
   SQL_INIT_MODE=always
   FRONTEND_URL=https://<your frontend domain>
   BREVO_API_KEY=...
   MAIL_FROM=no-reply@igirerwanda.org
   MAIL_FROM_NAME=SheCanCODE
   CLOUDINARY_CLOUD_NAME=...
   CLOUDINARY_API_KEY=...
   CLOUDINARY_API_SECRET=...
   ```

   Put `APP_JWT_SECRET` in **Project Settings → Shared Variables** instead and reference
   it as `APP_JWT_SECRET=${{shared.APP_JWT_SECRET}}` here and in the stipend service —
   the two services must use the identical value.
3. **Settings → Networking → Generate Domain**. Railway terminates HTTPS and injects
   `PORT`; the app listens on it.

### ⚠️ First boot, then switch `SQL_INIT_MODE` to `never`

`schema.sql` **drops and recreates every table** and `data.sql` seeds demo data
whenever `SQL_INIT_MODE=always`. Use it only for the very first deploy to create the
schema and the default admin, then:

1. Wait for the first deploy to turn healthy.
2. Change the variable to `SQL_INIT_MODE=never` (Railway redeploys).
3. From then on **never** set it back to `always` – doing so wipes production data.

### ⚠️ Change the seeded admin password immediately

`data.sql` creates `admin@shecancode.org` with a password that is in this public repo.
There is no change-password endpoint yet, so set a new one in SQL:

```sh
# bcrypt hash of the new password (Spring accepts $2y$ hashes)
htpasswd -nbBC 10 "" 'your-new-strong-password' | tr -d ':\n'; echo
```

Then in Railway open **AttendanceDB → Data → Query** (or `railway connect AttendanceDB`):

```sql
UPDATE app_user SET password = '<hash from above>' WHERE username = 'admin@shecancode.org';
-- The seeded demo trainer shares the same public password; remove or reset it:
DELETE FROM app_user WHERE username = 'trainer1@shecancode.org';
```

## 4. Stipend Service

Deploy it into **this same project** following `RAILWAY.md` in the Stipend-Service repo.

## Checks

- `https://<attendance domain>/actuator/health` → `{"status":"UP"}`
- `https://<attendance domain>/swagger-ui/index.html`
- `kafka` logs show `Kafka Server started`; attendance logs show no
  `Connection to node -1 ... could not be established`.

If the apps cannot reach `kafka.railway.internal` (older Railway environments are
IPv6-only on the private network), add `JAVA_OPTS=-XX:MaxRAMPercentage=75.0 -Djava.net.preferIPv6Addresses=true`
to the attendance and stipend services.
