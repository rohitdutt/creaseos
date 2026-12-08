terraform {
  required_version = ">= 1.10"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }

  # Remote state with locking. Create the bucket once by hand (versioning on, public access blocked), then uncomment,
  # change the names and run `terraform init -migrate-state`. `use_lockfile` needs Terraform 1.10+ and no DynamoDB table.
  # Never put access keys here; the backend uses the same AWS credentials as the provider.
  #
  # backend "s3" {
  #   bucket       = "my-creaseos-tfstate"
  #   key          = "creaseos/prod/terraform.tfstate"
  #   region       = "ap-south-1"
  #   encrypt      = true
  #   use_lockfile = true
  #   # Older Terraform: drop use_lockfile and use dynamodb_table = "my-creaseos-tflock" (hash key LockID, type S).
  # }
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project   = "creaseos"
      ManagedBy = "terraform"
    }
  }
}
