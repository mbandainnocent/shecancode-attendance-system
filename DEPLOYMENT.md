# SheCanCODE: deploy and configure everything

Both APIs, their databases and Kafka run on **one DigitalOcean Droplet**. Jenkins tests every change and deploys `main` to it.
Every setting you must fill in is in [Configure](#2-configure).

| Application | Repository | Listens on (server only) | Database |
|---|---|---|---|
| Attendance API | `mbandainnocent/shecancode-attendance-system` | 127.0.0.1:8085 | `shecancode-postgres` / `shecancode` |
| Stipend API | `mbandainnocent/Stipend-Service` | 127.0.0.1:8080 | `stipend-postgres` / `stipenddb` |
| Website | `SCC-FN` | its own server, see its `deploy/README.md` | none |

```
Browser ── HTTPS ──> Website (nginx) ── /api ──────────> Attendance API ──┐
                                     └─ /stipend-api ──> Stipend API <────┴── Kafka
                                              (all on the Droplet, behind Caddy for HTTPS)
```

The browser only talks to the website. Attendance owns Kafka and the Docker network, and sends students and
attendance to stipend through Kafka.

**The order to work in:** 1 Droplet, 2 settings, 3 Jenkins, 4 deploy (4b when moving from AWS), 5 check.
Do each part once.

**Cost:** about **$28.80 a month**: the 4 GB Droplet ($24.00) plus weekly backups ($4.80). The reserved IP is
free while it is attached to the Droplet, and Caddy, `sslip.io` and Jenkins on your own machine cost nothing.
In *Billing > Budget alerts*, set an alert a little above that, e.g. **$32**, so it only fires when something
unexpected was added.

## 1. DigitalOcean: the API server

### 1.1 The Droplet

| Field | Choose |
|---|---|
| Name | `igire-stipend-production` |
| Project | `IGIRE RWANDA PMS` |
| Region | Frankfurt (`fra1`) |
| Image | Ubuntu 24.04 (LTS) x64 |
| Size | Basic, Regular SSD: **2 vCPUs, 4 GB, 80 GB** (2 GB is too little to build the images on it) |
| Authentication | **SSH key** only. Make it on the machine that runs Jenkins: `ssh-keygen -t ed25519 -f ~/.ssh/igire_do -C igire-digitalocean`, and add only `~/.ssh/igire_do.pub` to DigitalOcean. Never share `~/.ssh/igire_do`. |
| Backups | Weekly |

### 1.2 Give it a fixed address

*Networking > Reserved IPs > Assign* to `igire-stipend-production`. Without this the address changes if the
Droplet is ever rebuilt. It is written `203.0.113.10` below: put in yours.

### 1.3 Firewall

*Networking > Firewalls > Create Firewall*, named `igire-api`, applied to the Droplet:

| Inbound | Sources |
|---|---|
| SSH, TCP 22 | **your IP only**, plus the public IP of the Jenkins machine if it is another one |
| HTTP, TCP 80 | all IPv4, all IPv6 (Caddy needs it for certificates) |
| HTTPS, TCP 443 | all IPv4, all IPv6 |

Do not open 8080, 8085, 5432 or 9092. Nothing outside the server needs them, and Kafka has no password.
If Jenkins runs on a laptop at home, its IP can change: when a deploy fails with `Connection timed out` on
port 22, update the SSH rule (`curl -s https://ifconfig.me` shows the current address).

### 1.4 Prepare it

```bash
ssh -i ~/.ssh/igire_do root@203.0.113.10
```

As root, once:

```bash
apt-get update && apt-get -y upgrade
curl -fsSL https://get.docker.com | sh          # Docker with the compose and buildx plugins
adduser --disabled-password --gecos "" deploy
usermod -aG docker deploy
install -d -m 700 -o deploy -g deploy /home/deploy/.ssh
install -m 600 -o deploy -g deploy ~/.ssh/authorized_keys /home/deploy/.ssh/authorized_keys
# 2 GB of swap, so that a build never runs out of memory
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
# Only keys, and no root login from now on
sed -i 's/^#\?PermitRootLogin.*/PermitRootLogin no/; s/^#\?PasswordAuthentication.*/PasswordAuthentication no/' /etc/ssh/sshd_config
systemctl restart ssh
exit
```

Ubuntu installs security updates by itself (`unattended-upgrades`). From now on log in as `deploy`:

```bash
ssh -i ~/.ssh/igire_do deploy@203.0.113.10
docker compose version     # 2.24 or newer
git clone https://github.com/mbandainnocent/shecancode-attendance-system.git
git clone https://github.com/mbandainnocent/Stipend-Service.git
```

Both repositories are public, so the server needs no GitHub key to read them. Jenkins deploys exactly the
commit it tested: the server fetches it from these clones' `origin`, so they must stay these repositories.

### 1.5 HTTPS

`mkdir -p ~/caddy`, then write `~/caddy/Caddyfile`. These free names point at the IP inside them, so there is no
domain to buy. Use dashes instead of dots. With your own domain, put its names here instead and add an A record
for each, pointing at the reserved IP.

```
attendance-203-0-113-10.sslip.io {
    reverse_proxy 127.0.0.1:8085
}
stipend-203-0-113-10.sslip.io {
    reverse_proxy 127.0.0.1:8080
}
```
```bash
docker run -d --name caddy --restart unless-stopped --network host \
  -v ~/caddy/Caddyfile:/etc/caddy/Caddyfile:ro -v caddy_data:/data -v caddy_config:/config caddy:2
```

Caddy gets and renews the certificates itself. Until the first deploy both addresses answer 502: that is expected.

## 2. Configure

Create each `.env` on the server, never in git, then `chmod 600 .env`. When moving from AWS, copy the two `.env`
files from the old server instead (see [4b](#4b-moving-from-aws)) and only change what is different.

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
| `SPRING_PROFILES_ACTIVE` | `prod`. **Never `dev`**: it opens a test-only stipend endpoint |

**Website, `~/SCC-FN/.env`** (on the website's server)

| Setting | Value |
|---|---|
| `VUE_APP_API_BASE_URL` | `/api/v1` |
| `VUE_APP_USE_MOCKS` | `false`, so that nothing but the API supplies data |
| `SCC_API_UPSTREAM` | `https://attendance-203-0-113-10.sslip.io` |
| `SCC_STIPEND_UPSTREAM` | `https://stipend-203-0-113-10.sslip.io` |

**Memory.** The five API containers are capped at about 2.1 GB together, which leaves room on 4 GB for builds.
To give the two apps more, set both of these in that app's `.env`: `APP_MEMORY=1g` and
`APP_JAVA_OPTS=-Xmx640m -XX:+UseSerialGC`.

After changing an API `.env`: `docker compose up -d` in that folder. A new `POSTGRES_PASSWORD` does not change
the password of a database that already exists.

## 3. Jenkins

Jenkins tests every change and deploys `main`. It can run on any Linux machine that can reach the Droplet over SSH,
for example the laptop that made the `igire_do` key.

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
| ID | `igire-do-ssh` (exactly this: the `Jenkinsfile`s look for it) |
| Username | `deploy` |
| Private key | *Enter directly*, then paste the whole `~/.ssh/igire_do` file |
| Passphrase | the key's passphrase, if you gave it one |

### 3.3 Create the two jobs

*New Item > Multibranch Pipeline*, twice:

| Field | First job | Second job |
|---|---|---|
| Name | `shecancode-attendance` | `shecancode-stipend` |
| Branch source | Git | Git |
| Project repository | `https://github.com/mbandainnocent/shecancode-attendance-system.git` | `https://github.com/mbandainnocent/Stipend-Service.git` |
| Build configuration | by Jenkinsfile, path `Jenkinsfile` | the same |
| Scan triggers | Periodically, every 5 minutes | the same |

Build `main` of **attendance first**. The stipend job tests against the image it leaves behind, and stops with
"Image not found" without it. For failure emails, set the global variable `NOTIFY_EMAIL`
(*Manage Jenkins > System > Global properties*) and the SMTP server on the same page.

### 3.4 Switch deployment on

Until now Jenkins tests and builds but never deploys. At the top of **both** `Jenkinsfile`s, fill in:

```groovy
host         : '203.0.113.10',
publicUrl    : 'https://attendance-203-0-113-10.sslip.io/actuator/health',   // stipend-203-0-113-10... in the stipend one
```

Leave `publicUrl` empty until HTTPS answers. Merge attendance first and let its deploy finish, then stipend.
If an AWS Jenkins job still deploys these repositories, switch it off first, so that one push does not deploy twice.

### 3.5 What each run does

| Stage | If it fails |
|---|---|
| Malware scan, before Maven runs anything | Nothing deployed |
| All tests, on a throwaway PostgreSQL | Nothing deployed |
| Build the image | Nothing deployed |
| Smoke test (attendance), full test through Kafka (stipend) | Nothing deployed |
| Deploy: back up the database, build that commit on the Droplet, start, check health | See [When a deploy fails](#6-when-a-deploy-fails) |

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

## 4b. Moving from AWS

Do this **instead of 4a**, before the first deploy to the Droplet: the deploy script only creates tables in a
database that has none, so restored data is never touched. Pick a quiet time; nothing written on AWS after
step 2 is moved.

1. **Freeze AWS.** Switch off the AWS Jenkins job (or empty `host` in its `Jenkinsfile`s), then on the AWS server
   stop both apps so that nothing writes any more:
   ```sh
   cd ~/backend/shecancode-attendance-system && docker compose stop attendance-app
   cd ~/backend/Stipend-Service && docker compose stop stipend-app
   ```
   (Use the folders the AWS server really has: `appDir` in the old `Jenkinsfile`s.)
2. **Dump both databases on AWS:**
   ```sh
   docker exec shecancode-postgres pg_dump -Fc -U postgres shecancode > attendance.dump
   docker exec stipend-postgres pg_dump -Fc -U stipend_app stipenddb > stipend.dump
   ```
3. **Copy the dumps and both `.env` files to the Droplet**, through your own machine (it has both keys):
   ```sh
   scp -i shecancode-api.pem ec2-user@<aws-ip>:'attendance.dump stipend.dump' .
   scp -i shecancode-api.pem ec2-user@<aws-ip>:backend/shecancode-attendance-system/.env attendance.env
   scp -i shecancode-api.pem ec2-user@<aws-ip>:backend/Stipend-Service/.env stipend.env
   scp -i ~/.ssh/igire_do attendance.dump stipend.dump deploy@203.0.113.10:
   scp -i ~/.ssh/igire_do attendance.env deploy@203.0.113.10:shecancode-attendance-system/.env
   scp -i ~/.ssh/igire_do stipend.env deploy@203.0.113.10:Stipend-Service/.env
   ```
   Keep `APP_JWT_SECRET` and the `POSTGRES_*` values as they are. Check the table in [2](#2-configure): the
   `COMPOSE_FILE` must include `deploy/docker-compose.prod.yml`, and neither file may say `SQL_INIT_MODE=always`
   or `SPRING_PROFILES_ACTIVE=dev`, or the deploy refuses to start. Then `chmod 600` both, and delete the copies on your own machine once everything works.
4. **Restore on the Droplet**, attendance first (it creates the Docker network stipend joins):
   ```sh
   cd ~/shecancode-attendance-system && docker compose up -d --wait postgres
   docker exec -i shecancode-postgres pg_restore -U postgres -d shecancode --no-owner < ~/attendance.dump
   cd ~/Stipend-Service && docker compose up -d --wait postgres
   docker exec -i stipend-postgres pg_restore -U stipend_app -d stipenddb --no-owner < ~/stipend.dump
   ```
   `pg_restore` may warn about objects that already exist; it must not end with `errors ignored on restore`
   above zero for tables you care about. Check: `docker exec shecancode-postgres psql -U postgres -d shecancode -c 'select count(*) from app_user'`.
5. **Deploy** with Jenkins ([3.4](#34-switch-deployment-on)): attendance, then stipend.
6. **Fill Kafka.** Kafka starts empty on the Droplet; anything that was still queued on AWS is re-sent from the
   databases. As an admin, call on the attendance API `POST /api/v1/admin/stipend-sync/students`, then
   `POST /api/v1/admin/stipend-sync/attendance`.
7. **Point the website at the Droplet:** change `SCC_API_UPSTREAM` and `SCC_STIPEND_UPSTREAM` (see [2](#2-configure)) and
   redeploy the website. Then check [5](#5-check-it-works).
8. **Keep AWS stopped, not deleted, for a week.** When nothing is missing, keep the two dumps somewhere safe and
   terminate the EC2 instance and release its Elastic IP, which AWS charges for while it is unused.

If the AWS data is older than the version with group moves, also follow [4c](#4c-updating-databases-that-already-hold-data)
after step 4.

## 4c. Updating databases that already hold data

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
3. From your own machine, `https://attendance-203-0-113-10.sslip.io/actuator/health` answers `UP`, and
   `nc -zv 203.0.113.10 9092` **fails** (Kafka is not reachable from outside).
4. On the website, as an admin: the user list opens, and an account can be edited.
5. As a trainer: "Assigned to you" lists their cohorts.
6. Mark a register, then calculate the month as finance: the new marks are counted, so Kafka works.

## 6. When a deploy fails

| Exit code | Meaning | What to do |
|---|---|---|
| 0 | Deployed and healthy | |
| 1 | Stopped before changing anything | Read the message: usually `.env` |
| 2 | Build failed, the live version is untouched | Fix the build |
| 3 | Unhealthy, rolled back to the previous version | `docker compose logs --tail 200` |
| 4 | The rollback failed too | Needs a person now |

A rollback restores the application, **not** the database. The last 7 backups of each database are in
`~/db-backups/<service>/` on the Droplet. The weekly Droplet backup includes them, but copy them off the server
too, for example every week from your own machine:
`scp -r -i ~/.ssh/igire_do deploy@203.0.113.10:db-backups ./igire-db-backups-$(date +%F)`.

| Problem | Cause |
|---|---|
| Deploy fails at once with `Connection timed out` | The firewall's SSH rule does not have the Jenkins machine's current IP ([1.3](#13-firewall)) |
| Stipend answers 401 to everybody | `APP_JWT_SECRET` differs between the two `.env` files |
| Stipend has no students or attendance | Kafka was down: `POST /api/v1/admin/stipend-sync/students`, then `/attendance` |
| Invitations do not arrive | `BREVO_API_KEY` missing, or `MAIL_FROM` not verified in Brevo |
| Build killed, `exit code 137` | Out of memory: check the swap is on (`swapon --show`) |
| HTTPS answers with a certificate error | Ports 80/443 closed in the firewall, or the name in the Caddyfile has the wrong IP |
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
