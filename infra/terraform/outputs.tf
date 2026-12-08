output "public_ip" {
  description = "Elastic IP. Point your domain's A record here and set SITE_ADDRESS to the domain."
  value       = aws_eip.app.public_ip
}

output "ssh_command" {
  description = "SSH command (replace the key path)."
  value       = "ssh -i <path-to-${var.key_pair_name}.pem> ubuntu@${aws_eip.app.public_ip}"
}

output "ecr_api_repository_url" {
  value = aws_ecr_repository.this["api"].repository_url
}

output "ecr_web_repository_url" {
  value = aws_ecr_repository.this["web"].repository_url
}

output "ecr_registry" {
  description = "Registry host for `docker login`."
  value       = "${data.aws_caller_identity.current.account_id}.dkr.ecr.${var.region}.amazonaws.com"
}

output "instance_id" {
  value = aws_instance.app.id
}
