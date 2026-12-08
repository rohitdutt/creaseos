# creaseos on AWS (Terraform)

Creates in one region: security group (SSH from one CIDR, 80/443 open), one Ubuntu 24.04 x86 EC2 instance in the
default VPC with an Elastic IP, an IAM instance role that can only pull from ECR, two ECR repositories
(`creaseos/api`, `creaseos/web`) and user-data that installs Docker, the compose plugin and the AWS CLI.
The server runs pushed images from ECR with `infra/deploy/docker-compose.prod.yml`; there is no git checkout on it.

Nothing here touches AWS until **you** run it. No secrets live in these files; `.env` is copied to the host by hand.

## Prerequisites
- Terraform 1.10+ and AWS CLI, signed in to the right account (`aws sts get-caller-identity`).
- An existing EC2 key pair in the target region (its **name** goes in `key_pair_name`).
- Your public IP: `curl -s https://checkip.amazonaws.com`, used as `my_ip_cidr` with `/32`.
- Your current instance (16.176.1.175) is in an unknown region. Find it with
  `aws ec2 describe-addresses --region <r> --filters Name=public-ip,Values=16.176.1.175` (16.176.x.x is most likely
  ap-southeast-2, Sydney, but check). This stack creates a **new** server; it does not adopt the old one. Pick the
  region you want and set `region` (default `ap-south-1`).

## 1. Create the infrastructure
```sh
cd infra/terraform
cp terraform.tfvars.example terraform.tfvars   # edit: key_pair_name, my_ip_cidr, region
terraform init
terraform fmt -check && terraform validate
terraform plan -out tfplan
terraform apply tfplan
terraform output
```
For remote state with locking, uncomment the `backend "s3"` block in `versions.tf` (after creating the bucket) and
run `terraform init -migrate-state`. State can contain sensitive values, so keep the bucket private and encrypted.

First boot takes a few minutes; wait for `ssh ubuntu@<ip> ls /var/lib/cloud/instance/creaseos-bootstrapped`.

## 2. Build and push images (from your Mac, Apple silicon needs `--platform`)
```sh
REGION=ap-south-1
REGISTRY=$(terraform output -raw ecr_registry)
aws ecr get-login-password --region $REGION | docker login --username AWS --password-stdin $REGISTRY
TAG=$(git rev-parse --short HEAD)
docker buildx build --platform linux/amd64 -t $(terraform output -raw ecr_api_repository_url):$TAG \
  -t $(terraform output -raw ecr_api_repository_url):latest --push ../../backend
docker buildx build --platform linux/amd64 -t $(terraform output -raw ecr_web_repository_url):$TAG \
  -t $(terraform output -raw ecr_web_repository_url):latest --push ../../web
```

## 3. Configure and start on the server
```sh
IP=$(terraform output -raw public_ip)
scp -i ~/.ssh/<key>.pem ../deploy/docker-compose.prod.yml ../Caddyfile ubuntu@$IP:/opt/creaseos/
scp -i ~/.ssh/<key>.pem ../../.env.example ubuntu@$IP:/opt/creaseos/.env   # then edit it on the server
ssh -i ~/.ssh/<key>.pem ubuntu@$IP
```
On the server:
```sh
cd /opt/creaseos
nano .env          # DB_PASSWORD, DB_ROOT_PASSWORD, JWT_SECRET, AADHAAR_PEPPER (openssl rand -hex 32),
                   # SITE_ADDRESS=<your domain>, APP_STORAGE_* for Cloudflare R2, BOOTSTRAP_ADMIN_*; chmod 600 .env
ecr-login
docker compose --env-file ecr.env --env-file .env -f docker-compose.prod.yml pull
docker compose --env-file ecr.env --env-file .env -f docker-compose.prod.yml up -d
```
Point your domain's A record at the Elastic IP **before** the first start so Caddy can obtain a certificate.
After the first admin login, delete `BOOTSTRAP_ADMIN_PASSWORD` from `.env` and re-run `up -d`.

## Deploying a new version
Repeat step 2 with a new tag, then on the server run `ecr-login`, `pull`, `up -d` (set `IMAGE_TAG=<tag>` in `.env`
to pin a version; it defaults to `latest`).

## Notes
- `ami` and `user_data` are ignored after creation, so a newer Ubuntu image or an edit never replaces the server and
  its database. To rebuild deliberately: `terraform apply -replace=aws_instance.app`.
- The root volume is kept on termination (`delete_on_termination = false`); MySQL data is in a Docker volume on it.
  Back it up with `infra/scripts/backup-mysql-to-r2.sh`.
- **t3.micro (1 GB RAM) is very tight.** MySQL, Redis, the JVM, Caddy and Docker share it. The prod compose caps the JVM
  heap at 320 MB (serial GC), MySQL's buffer pool at 128 MB (performance schema off) and Redis at 64 MB, and user-data adds
  2 GB swap, so expect slow first requests, slow startup (give the backend a couple of minutes) and swapping under load.
  Watch `free -m` and `docker stats`, and watch the CPU credit balance in CloudWatch (burstable instance).
  Fallbacks, in order: set `instance_type = "t3.small"`/`"t3.medium"` and re-apply (stops and restarts the instance, the
  Elastic IP and volume stay); or move MySQL to RDS (db.t4g.micro) and drop the `mysql` service. The latter is not in
  this stack yet.
- Tear down: `terraform destroy` (ECR repositories must be empty or removed first; the volume is left behind on purpose).
