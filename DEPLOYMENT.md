# SheCanCODE: deploy and configure everything

One guide for the three applications. Every setting you must fill in is in [Configure](#2-configure).

| Application | Repository | Listens on (server only) | Database |
|---|---|---|---|
| Attendance API | `shecancode-attendance-system` | 127.0.0.1:8085 | `shecancode-postgres` / `shecancode` |
| Stipend API | `Stipend-Service` | 127.0.0.1:8080 | `stipend-postgres` / `stipenddb` |
| Website | `SCC-FN` | its own server, see its `deploy/README.md` | none |

```
Browser ── HTTPS ──> Website (nginx) ── /api ──────────> Attendance API ──┐
                                     └─ /stipend-api ──> Stipend API <────┴── Kafka
```

The browser only talks to the website. Attendance owns Kafka and the Docker network, and sends students
and attendance to stipend through Kafka.

**The order to work in:** 1 AWS server, 2 settings, 3 Jenkins, 4 deploy, 5 check. Do each part once.

## 1. AWS: create the API server

Creating the server starts AWS charges. Set a budget alert first (*Billing > Budgets*).

### 1.1 Launch it

In the AWS console, region **us-east-1**, open *EC2 > Launch instance*:

| Field | Choose |
|---|---|
| Name | `shecancode-api` |
| Image | Amazon Linux 2023, 64-bit (x86) |
| Type | `t3.medium` (4 GB of memory). 2 GB is too little to build the images on it |
| Key pair | *Create new*: `shecancode-api`, ED25519, `.pem`. Keep the file safe: it cannot be downloaded twice |
| Network | Default VPC, *Auto-assign public IP* on |
| Security group | *Create new*: SSH (22) from **My IP** only; HTTP (80) and HTTPS (443) from anywhere |
| Storage | 30 GB, gp3, encrypted |

Do not open 8080, 8085, 5432 or 9092. Nothing outside the server needs them.

### 1.2 Give it a fixed address

*EC2 > Elastic IPs > Allocate*, then *Actions > Associate* with `shecancode-api`. Without this the address
changes when the server stops. It is written `1.2.3.4` below: put in yours.

### 1.3 Prepare it

```bash
chmod 400 shecancode-api.pem
ssh -i shecancode-api.pem ec2-user@1.2.3.4
```

On the server:

```bash
sudo dnf install -y docker git
sudo systemctl enable --now docker
sudo usermod -aG docker ec2-user
sudo mkdir -p /usr/local/lib/docker/cli-plugins
sudo curl -fsSL -o /usr/local/lib/docker/cli-plugins/docker-compose \
  https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64
sudo chmod +x /usr/local/lib/docker/cli-plugins/docker-compose
# 2 GB of swap, so that a build never runs out of memory
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
exit
```

Connect again, so that the `docker` group applies, and check: `docker compose version` must be 2.24 or newer,
and `docker buildx version` 0.17 or newer (if it is older or missing, install it the same way from
<https://github.com/docker/buildx/releases>). Then:

```bash
git clone https://github.com/Derrick-MUGISHA/shecancode-attendance-system.git
git clone https://github.com/Derrick-MUGISHA/Stipend-Service.git
```

Both repositories are public, so the server needs no GitHub key to read them.

### 1.4 HTTPS

`mkdir -p ~/caddy`, then write `~/caddy/Caddyfile`. These free names point at the IP inside them, so there is
no domain to buy. Use dashes instead of dots:

```
attendance-1-2-3-4.sslip.io {
    reverse_proxy 127.0.0.1:8085
}
stipend-1-2-3-4.sslip.io {
    reverse_proxy 127.0.0.1:8080
}
```
```bash
docker run -d --name caddy --restart unless-stopped --network host \
  -v ~/caddy/Caddyfile:/etc/caddy/Caddyfile:ro -v caddy_data:/data -v caddy_config:/config caddy:2
```

Caddy gets and renews the certificates itself. Until the first deploy both addresses answer 502: that is expected.

## 2. Configure

Create each `.env` on the server, never in git, then `chmod 600 .env`.

**`~/shecancode-attendance-system/.env`**

| Setting | Value |
|---|---|
| `COMPOSE_FILE` | `docker-compose.yaml:deploy/docker-compose.prod.yml` |
| `POSTGRES_DB` | `shecancode` |
| `POSTGRES_USER` | `postgres` |
| `POSTGRES_PASSWORD` | output of `openssl rand -hex 24` |
| `APP_JWT_SECRET` | output of `openssl rand -hex 48` |
| `SQL_INIT_MODE` | `never`. **`always` wipes the database** |
| `FRONTEND_URL` | the website's `https://` address, used in email links |
| `APP_CORS_ALLOWED_ORIGINS` | empty: the website forwards requests itself |
| `BREVO_API_KEY` | from Brevo. Without it no invitation or password email is sent |
| `MAIL_FROM`, `MAIL_FROM_NAME` | a sender address verified in Brevo, and its display name |
| `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | from Cloudinary, for profile photos |

**`~/Stipend-Service/.env`**

| Setting | Value |
|---|---|
| `COMPOSE_FILE` | `docker-compose.yaml:deploy/docker-compose.prod.yml` |
| `POSTGRES_DB` | `stipenddb` |
| `POSTGRES_USER` | `stipend_app` |
| `POSTGRES_PASSWORD` | another `openssl rand -hex 24` |
| `APP_JWT_SECRET` | **exactly the same value as attendance**, or every stipend request is refused |
| `SPRING_PROFILES_ACTIVE` | `prod` |

**Website, `~/SCC-FN/.env`**

| Setting | Value |
|---|---|
| `VUE_APP_API_BASE_URL` | `/api/v1` |
| `VUE_APP_USE_MOCKS` | `false`, so that nothing but the API supplies data |
| `SCC_API_UPSTREAM` | `https://attendance-1-2-3-4.sslip.io` |
| `SCC_STIPEND_UPSTREAM` | `https://stipend-1-2-3-4.sslip.io` |

**Memory.** The five API containers are capped at about 2.1 GB together. To give the two apps more, set both
of these in that app's `.env`: `APP_MEMORY=1g` and `APP_JAVA_OPTS=-Xmx640m -XX:+UseSerialGC`.

After changing an API `.env`: `docker compose up -d` in that folder. Website: see its `deploy/README.md`.
A new `POSTGRES_PASSWORD` does not change the password of a database that already exists.

## 3. Jenkins

Jenkins tests every change and deploys `main`. It can run on any Linux machine that can reach the server.

### 3.1 What the Jenkins machine needs

| Tool | Check it, as the `jenkins` user |
|---|---|
| Java 21 JDK in `/usr/lib/jvm/temurin-21-jdk` | `sudo -u jenkins /usr/lib/jvm/temurin-21-jdk/bin/javac -version` |
| Maven | `sudo -u jenkins mvn -v` |
| Docker, usable by `jenkins` | `sudo -u jenkins docker ps` |
| Python 3, git, curl, ssh | `sudo -u jenkins python3 --version` |

If Docker answers "permission denied": `sudo usermod -aG docker jenkins && sudo systemctl restart jenkins`.
If the JDK is somewhere else, change `JAVA_HOME` in both `Jenkinsfile`s.

Plugins (*Manage Jenkins > Plugins*): **Pipeline**, **Pipeline: Multibranch**, **Git**, **Credentials Binding**,
**SSH Credentials**, **JUnit**, **Timestamper**, and **Mailer** for the failure emails.

### 3.2 Give Jenkins the server's key

*Manage Jenkins > Credentials > System > Global credentials > Add Credentials*:

| Field | Value |
|---|---|
| Kind | SSH Username with private key |
| ID | `scc-ec2-production-ssh` (exactly this: the `Jenkinsfile`s look for it; the website job uses the same one) |
| Username | `ec2-user` |
| Private key | *Enter directly*, then paste the whole `shecancode-api.pem` file |

The server's firewall only accepts SSH from "My IP". If Jenkins has another address, add that address to port 22 too.

### 3.3 Create the two jobs

*New Item > Multibranch Pipeline*, twice:

| Field | First job | Second job |
|---|---|---|
| Name | `shecancode-attendance` | `shecancode-stipend` |
| Branch source | Git | Git |
| Project repository | `https://github.com/Derrick-MUGISHA/shecancode-attendance-system.git` | `https://github.com/Derrick-MUGISHA/Stipend-Service.git` |
| Build configuration | by Jenkinsfile, path `Jenkinsfile` | the same |
| Scan triggers | Periodically, every 5 minutes | the same |

Build `main` of **attendance first**. The stipend job tests against the image it leaves behind, and stops with
"Image not found" without it. For failure emails, set the global variable `NOTIFY_EMAIL`
(*Manage Jenkins > System > Global properties*) and the SMTP server on the same page.

### 3.4 Switch deployment on

Until now Jenkins tests and builds but never deploys. At the top of **both** `Jenkinsfile`s, fill in:

```groovy
host         : '1.2.3.4',
publicUrl    : 'https://attendance-1-2-3-4.sslip.io/actuator/health',   // stipend-1-2-3-4... in the stipend one
```

Leave `publicUrl` empty until HTTPS answers. Merge attendance first and let its deploy finish, then stipend.

### 3.5 What each run does

| Stage | If it fails |
|---|---|
| Malware scan, before Maven runs anything | Nothing deployed |
| All tests, on a throwaway PostgreSQL | Nothing deployed |
| Build the image | Nothing deployed |
| Smoke test (attendance), full test through Kafka (stipend) | Nothing deployed |
| Deploy: back up the database, build that commit, start, check health | See [When a deploy fails](#6-when-a-deploy-fails) |

To run it by hand: the job > `main` > *Build with Parameters*. `none` only tests, `production` deploys, `auto`
follows the branch.

## 4a. First deploy, empty databases

Attendance first, then stipend. The tables are created for you; skip the migrations.

The demo logins (admin, trainer, accountant and participant) are disabled because their password is public. Set your own admin password:

```sh
HASH=$(docker run --rm httpd:2-alpine htpasswd -nbBC 10 "" 'your-strong-password' | tr -d ':\n')
docker exec shecancode-postgres psql -U postgres -d shecancode \
  -c "update app_user set password='$HASH', enabled=true where username='admin@shecancode.org'"
```

## 4b. Updating databases that already hold data

This applies to the version with group moves, stored agreements and account editing, wherever the
databases are now. **Back both up first, and keep this order:**

| Step | What | Where |
|---|---|---|
| 1 | Run `009_student_group_moves.sql` | stipend database |
| 2 | Deploy stipend | |
| 3 | Deploy attendance | |
| 4 | Run `005_group_moves_terms_and_names.sql` | attendance database |
| 5 | `POST /api/v1/admin/stipend-sync/students` as an admin | attendance API |
| 6 | Recalculate the months not yet approved | website, as finance |
| 7 | Deploy the website | |

With Jenkins, before step 2, run the attendance job with `DEPLOY_ENV` = `none`: the stipend job tests against
the image it builds. Pause the attendance job's automatic builds first, because a push to `main` deploys on its own.

The files are in `src/main/resources/db/manual-migrations/` of each repository; run any earlier number
that database has not had, in order. On the server:

```sh
docker exec -i stipend-postgres psql -U stipend_app -d stipenddb -v ON_ERROR_STOP=1 < 009_student_group_moves.sql
docker exec -i shecancode-postgres psql -U postgres -d shecancode -v ON_ERROR_STOP=1 < 005_group_moves_terms_and_names.sql
```

Approved and paid stipends are never changed. Participants who signed the agreement before this version
are asked once more, because that signature was only in their browser.

## 5. Check it works

1. `docker compose ps` in both folders: everything is up.
2. `curl -fsS http://127.0.0.1:8085/actuator/health` and the same on `8080` answer `UP`.
3. On the website, as an admin: the user list opens, and an account can be edited.
4. As a trainer: "Assigned to you" lists their cohorts.
5. Mark a register, then calculate the month as finance: the new marks are counted, so Kafka works.

## 6. When a deploy fails

| Exit code | Meaning | What to do |
|---|---|---|
| 0 | Deployed and healthy | |
| 1 | Stopped before changing anything | Read the message: usually `.env` |
| 2 | Build failed, the live version is untouched | Fix the build |
| 3 | Unhealthy, rolled back to the previous version | `docker compose logs --tail 200` |
| 4 | The rollback failed too | Needs a person now |

A rollback restores the application, **not** the database. The last 7 backups of each database are in
`~/db-backups/<service>/`. They are on the same server, so copy them elsewhere too.

| Problem | Cause |
|---|---|
| Stipend answers 401 to everybody | `APP_JWT_SECRET` differs between the two `.env` files |
| Stipend has no students or attendance | Kafka was down: `POST /api/v1/admin/stipend-sync/students`, then `/attendance` |
| Invitations do not arrive | `BREVO_API_KEY` missing, or `MAIL_FROM` not verified in Brevo |
| Website container restarts | An upstream is missing or is not `https://` |

## 7. On your own computer

```sh
cd shecancode-attendance-system && docker compose up -d     # http://localhost:8085
cd ../Stipend-Service && docker compose up -d               # http://localhost:8086, needs the first one running
```

Demo logins: `admin@shecancode.org`, `trainer1@shecancode.org`, `finance1@shecancode.org` and `existing@example.com`.
Their password is the example in `LoginRequest.java`. To rebuild after changing code, add `--build`.
To start again from the demo data (**this wipes the attendance database**), start attendance once with
`SQL_INIT_MODE=always docker compose up -d`, then again without it.
