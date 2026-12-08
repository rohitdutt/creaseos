variable "region" {
  description = "AWS region for everything in this stack."
  type        = string
  default     = "ap-south-1"
}

variable "name" {
  description = "Name prefix for resources and ECR repositories."
  type        = string
  default     = "creaseos"
}

variable "key_pair_name" {
  description = "Name of an EXISTING EC2 key pair in the chosen region. Terraform does not create or store keys."
  type        = string
}

variable "my_ip_cidr" {
  description = "The only address range allowed to SSH in, for example 203.0.113.7/32. Do not use 0.0.0.0/0."
  type        = string

  validation {
    condition     = can(cidrhost(var.my_ip_cidr, 0)) && var.my_ip_cidr != "0.0.0.0/0"
    error_message = "my_ip_cidr must be a valid CIDR such as 203.0.113.7/32 and must not be 0.0.0.0/0."
  }
}

variable "instance_type" {
  description = "EC2 instance type (x86_64). t3.micro has only 1 GB RAM and is very tight for MySQL plus the JVM; t3.small or t3.medium is safer."
  type        = string
  default     = "t3.micro"
}

variable "root_volume_gb" {
  description = "Root EBS volume size in GB. MySQL data and Docker images live here."
  type        = number
  default     = 30
}

variable "ubuntu_ssm_parameter" {
  description = "Public SSM parameter that resolves to the Ubuntu AMI id (x86_64)."
  type        = string
  default     = "/aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id"
}

variable "ecr_keep_images" {
  description = "How many recent images each ECR repository keeps."
  type        = number
  default     = 15
}
