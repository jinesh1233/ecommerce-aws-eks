#!/usr/bin/env bash
# Build all 5 microservice images and push them to Amazon ECR.
#
# Usage:
#   export AWS_ACCOUNT_ID=123456789012     # <-- YOUR account ID
#   export AWS_REGION=ap-south-1
#   export IMAGE_TAG=$(git rev-parse --short HEAD)   # or: latest
#   ./scripts/build-and-push.sh
#
# Prerequisite: ECR repositories exist (terraform apply creates them)
# and you are logged in to AWS (aws configure / SSO).
set -euo pipefail

: "${AWS_ACCOUNT_ID:?Set AWS_ACCOUNT_ID to your 12-digit AWS account ID}"
AWS_REGION="${AWS_REGION:-ap-south-1}"
IMAGE_TAG="${IMAGE_TAG:-latest}"
REGISTRY="${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_REGION}.amazonaws.com"
SERVICES=(ui cart orders catalog checkout)

echo "Logging in to ECR (${REGISTRY})..."
aws ecr get-login-password --region "${AWS_REGION}" \
  | docker login --username AWS --password-stdin "${REGISTRY}"

for svc in "${SERVICES[@]}"; do
  image="${REGISTRY}/ecommerce/${svc}:${IMAGE_TAG}"
  echo "==> Building ${image}"
  docker build -t "${image}" "services/${svc}"
  echo "==> Pushing ${image}"
  docker push "${image}"
done

echo
echo "Done. Set this tag in helm/ecommerce/values.yaml (image.tag): ${IMAGE_TAG}"
echo "ECR scan-on-push results: AWS Console -> ECR -> ecommerce/<service> -> Scan findings"
