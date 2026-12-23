# Deployment files

Production runs on DigitalOcean App Platform. Setup, every setting, Jenkins and troubleshooting
are in [`DIGITALOCEAN-DEPLOY-GUIDE.md`](../DIGITALOCEAN-DEPLOY-GUIDE.md).

- `deploy-do.sh` is run by Jenkins after every check has passed. It pushes the tested image to the
  Container Registry, points the App Platform app at it and checks it is healthy.
- `deploy-remote.sh` and `docker-compose.prod.yml` are for the earlier single-server (EC2) setup in
  [`DEPLOYMENT.md`](../DEPLOYMENT.md). Jenkins no longer uses them.
