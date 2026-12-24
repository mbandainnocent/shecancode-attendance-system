# Deployment files

Production runs on one DigitalOcean Droplet. Setup, every setting, the deploy order and troubleshooting are in [`DEPLOYMENT.md`](../DEPLOYMENT.md).

- `deploy-remote.sh` runs on the server: backup, build, start, health check, rollback.
- `docker-compose.prod.yml` holds the production overrides.
