# Deploying to the EC2 host (Docker Hub images)

Target: Ubuntu on a t3.micro (1 GB RAM). Images are built on your Mac for `linux/amd64` and pushed to Docker Hub; the server only pulls them.

Terraform (`infra/terraform/`) is optional and not needed for this deploy: it is for creating a new AWS host with ECR, and it is not used here. Use your existing server and Docker Hub as described below.

```bash
# On the Mac, from the repo root (replace YOURUSER)
docker buildx build --platform linux/amd64 -t YOURUSER/creaseos-api:1.0.1 --push ./backend
docker buildx build --platform linux/amd64 -t YOURUSER/creaseos-web:1.0.1 --push ./web
```

## One-time server setup

Install Docker Engine and the compose plugin (<https://docs.docker.com/engine/install/ubuntu/>), then add swap, because the stack does not fit in 1 GB of RAM without it:

```bash
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
echo 'vm.swappiness=30' | sudo tee /etc/sysctl.d/99-creaseos.conf && sudo sysctl --system
```

Keep container logs from filling the disk:

```bash
echo '{ "log-driver": "json-file", "log-opts": { "max-size": "20m", "max-file": "5" } }' | sudo tee /etc/docker/daemon.json
sudo systemctl restart docker
```

The compose file already caps the JVM heap at 320 MB, MySQL's buffer pool at 128 MB and Redis at 64 MB.

## Deploy

On the server (skip the login if your images are public; a private repo needs an access token from Docker Hub, not your password):

```bash
docker login -u YOURUSER
mkdir -p ~/creaseos
```

From the Mac, in the repo root. Fill `.env` from `.env.example` first, and add `DOCKERHUB_USER=YOURUSER` (optionally `IMAGE_TAG=1.0.1`) and `SITE_ADDRESS=your.domain`:

```bash
scp -i ~/key.pem .env ubuntu@SERVER:~/creaseos/.env
scp -i ~/key.pem infra/deploy/docker-compose.prod.yml ubuntu@SERVER:~/creaseos/docker-compose.yml
scp -i ~/key.pem infra/Caddyfile ubuntu@SERVER:~/creaseos/Caddyfile
```

On the server:

```bash
cd ~/creaseos
docker compose pull
docker compose up -d
docker compose ps
```

The security group must allow ports 80 and 443 (443/udp for HTTP/3), and `SITE_ADDRESS` must point at the server for Caddy to get a certificate.

## Document storage

Without S3/R2 credentials the backend stores KYC documents on disk in the `uploads` Docker volume (`/data/uploads` in the container) and serves them through short-lived signed links, so nothing extra is needed on a single host. Back it up with the rest of the host (for example `docker run --rm -v creaseos_uploads:/d -v "$PWD":/b alpine tar czf /b/uploads.tgz -C /d .`). To move to R2 or S3 later set `APP_STORAGE_BUCKET`, `APP_STORAGE_ENDPOINT`, `APP_STORAGE_ACCESS_KEY` and `APP_STORAGE_SECRET_KEY` in `.env`; files already on disk are not migrated.

The compose file always runs the backend with profile `prod`, whatever `SPRING_PROFILES_ACTIVE` says in `.env`, so the demo-data seeder (profile `dev`) can never run on the server. Any demo users from an earlier start stay in MySQL; wipe the `mysql-data` volume if you want a clean database.

## Updating

Push a new tag from the Mac, set `IMAGE_TAG` in the server's `.env`, then run `docker compose pull && docker compose up -d` again.
