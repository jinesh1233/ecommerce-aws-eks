# Production-Ready E-Commerce Deployment on AWS EKS

A 5-microservice e-commerce application deployed on **Amazon EKS** with
**Terraform** (infrastructure as code), **Helm** (Kubernetes packaging),
**ArgoCD** (GitOps continuous delivery), **NGINX Ingress**, and images
stored in **Amazon ECR** with scan-on-push. CI builds and
vulnerability-scans every image with **Trivy** via GitHub Actions and
pushes to ECR using **OIDC** (no long-lived AWS keys).

Built by **Jinesh Kumar Behera** — DevSecOps portfolio project.

---

## ⚠️ COST WARNING — READ BEFORE YOU DEPLOY

**EKS is NOT free-tier eligible.** These resources bill **by the hour,
24×7, whether you use them or not**:

| Resource | Approx. cost (ap-south-1, verify current pricing) |
|---|---|
| EKS control plane | ~$0.10/hr ≈ **$73/month** |
| NAT gateway (1, as configured) | ~$0.045/hr ≈ **$32/month** + data processing |
| 2 × t3.medium worker nodes | ≈ **$65–70/month** |
| Load balancer (from Ingress) | ≈ **$16–20/month** + traffic |
| EBS volumes, ECR storage | a few $/month |
| **Total if left running** | **≈ $190–220/month (~$6–7/day)** |

Prices change — check the [AWS Pricing Calculator](https://calculator.aws)
before applying.

**Rules to stay safe:**
1. Deploy, demo, screenshot it for your portfolio — then **destroy it the same day**.
2. Set an **AWS Budgets alert** (e.g. $10) before you start: Billing → Budgets.
3. When done: `terraform destroy` (Step 8) and confirm in the AWS Console
   that the cluster, NAT gateway, and load balancer are gone. A forgotten
   NAT gateway alone is ~$32/month.

---

## Architecture

```
                              Internet
                                  |
                                  v
                    +-------------------------------+
                    |   AWS Load Balancer (public)  |
                    |   created by NGINX Ingress    |
                    +---------------+---------------+
                                    |
        +---------------------------+---------------------------+
        |              VPC 10.0.0.0/16 (2 AZs)                  |
        |                                                       |
        |  Public subnets:  LB + NAT gateway                    |
        |  Private subnets: EKS worker nodes (no public IPs)    |
        |                                                       |
        |   NGINX Ingress Controller                            |
        |     /                -> ui        (NGINX static)      |
        |     /api/cart        -> cart      (Java 17)           |
        |     /api/orders      -> orders    (Java 17)           |
        |     /api/catalog     -> catalog   (Go)  -> MySQL 8    |
        |     /api/checkout    -> checkout  (Node) -> Redis 7   |
        |                                                       |
        |   Each service: Deployment (2 replicas, rolling       |
        |   updates, /health probes, resource limits,           |
        |   non-root) + ClusterIP Service, packaged by Helm     |
        +---------------------------+---------------------------+
                                    |
   Developer / CI                   |              GitOps
   ----------------                 |              ----------------
   git push -> GitHub Actions       |              ArgoCD watches this
   build + Trivy scan -> ECR -------+              repo -> auto-syncs
   (OIDC, no AWS keys)   images     |              Helm chart to EKS
                                    |
   Terraform provisions: VPC, subnets, NAT, EKS cluster + node group,
   IAM roles, 5 ECR repositories (scan-on-push + lifecycle policy)
```

### Services

| Service | Stack | Port | Endpoints | Backing store |
|---|---|---|---|---|
| `ui` | Static HTML + NGINX (unprivileged) | 8080 | `/`, `/health` | — |
| `cart` | Java 17 (JDK HTTP server, Maven) | 8080 | `GET/POST /api/cart/items`, `/health` | in-memory |
| `orders` | Java 17 (JDK HTTP server, Maven) | 8080 | `GET/POST /api/orders`, `/health` | in-memory |
| `catalog` | Go (`net/http`, stdlib only) | 8080 | `GET /api/catalog/products`, `/health` | MySQL (env-wired, in-memory fallback) |
| `checkout` | Node.js (plain `http`, zero deps) | 8080 | `POST /api/checkout`, `/health` | Redis (env-wired, graceful fallback) |

The Java/Go/Node services are deliberately dependency-light so they build
fast and run anywhere; swapping in Spring Boot / a MySQL driver / Express
does not change any of the Docker, Helm, or Terraform wiring. Catalog and
checkout read `MYSQL_*` / `REDIS_*` env vars (passwords from a Kubernetes
Secret) and report backing-store status on `/health` instead of crashing
when the store is unreachable.

### Repository layout

```
.
├── services/               # 5 microservices, each with its own Dockerfile
│   ├── ui/                 #   index.html + nginx.conf
│   ├── cart/               #   Java + pom.xml
│   ├── orders/             #   Java + pom.xml
│   ├── catalog/            #   Go + go.mod
│   └── checkout/           #   Node.js server.js
├── terraform/              # VPC, EKS, node group, IAM, ECR (main/vpc/eks/ecr.tf)
├── helm/ecommerce/         # One chart: 5 services + MySQL + Redis + Ingress
├── k8s/                    # Plain manifests (namespace, ingress, mysql, redis, secrets.example)
├── argocd/application.yaml # GitOps Application (point it at your repo)
├── scripts/build-and-push.sh
├── docker-compose.yml      # Run everything locally, no AWS needed
└── .github/workflows/ci.yml# Build + Trivy scan + push to ECR via OIDC
```

---

## Prerequisites

- An **AWS account** with billing enabled + a **Budgets alert** set (see cost warning)
- [AWS CLI v2](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html) configured (`aws configure` or SSO) with permissions for VPC/EKS/ECR/IAM
- [Terraform](https://developer.hashicorp.com/terraform/install) ≥ 1.6
- [Docker](https://docs.docker.com/get-docker/)
- [kubectl](https://kubernetes.io/docs/tasks/tools/)
- [Helm](https://helm.sh/docs/intro/install/) ≥ 3
- A GitHub account (for the repo + ArgoCD + CI)

---

## What YOU must fill in (placeholders)

Search the repo for `CHANGE_ME` — every placeholder is marked:

| Placeholder | Where | Replace with |
|---|---|---|
| `CHANGE_ME_AWS_ACCOUNT_ID` | `helm/ecommerce/values.yaml` (×5 image repos) | Your 12-digit AWS account ID (`aws sts get-caller-identity`) |
| `ap-south-1` (region) | `values.yaml`, `terraform/variables.tf` | Your region if not Mumbai |
| `image.tag: "latest"` | `values.yaml` | The tag you pushed (git SHA preferred) |
| `CHANGE_ME_mysql_*`, `CHANGE_ME_redis_password` | `values.yaml` → `secrets:` | Real passwords — or use Secrets Manager + External Secrets (below) |
| `CHANGE_ME_GITHUB_USERNAME` | `argocd/application.yaml` → `repoURL` | Your GitHub username/repo |
| `AWS_ROLE_ARN`, `AWS_REGION` | GitHub repo → Settings → Variables | IAM role for OIDC (only if using CI push) |
| S3 backend bucket (optional) | `terraform/versions.tf` (commented) | Your state bucket + DynamoDB lock table |

**Secrets note:** placeholder passwords in `values.yaml` are for the demo
only. In real production, store secrets in **AWS Secrets Manager** and sync
them with **External Secrets Operator** (or Secrets Store CSI Driver), then
set `secrets.create: false` and `secrets.existingSecret: <synced-name>` in
`values.yaml`. Never commit real secrets to Git.

---

## Step 0 — Test locally first (free, no AWS)

```bash
docker compose up --build
# UI http://localhost:8081 | catalog http://localhost:8084/products
curl http://localhost:8082/health   # cart
curl http://localhost:8085/health   # checkout (shows redis: connected)
docker compose down -v
```

## Step 1 — Provision AWS infrastructure (Terraform)

```bash
cd terraform
terraform init
terraform plan        # read this carefully — it lists every resource + cost driver
terraform apply       # type "yes" — EKS takes ~15-20 minutes
terraform output      # note ecr_repository_urls + configure_kubectl command
```

This creates: VPC with public/private subnets across 2 AZs, internet
gateway, 1 NAT gateway, EKS cluster + managed node group (2 × t3.medium
in private subnets), IAM roles, and 5 ECR repositories with scan-on-push.

## Step 2 — Build & push images to ECR

```bash
cd ..
export AWS_ACCOUNT_ID=$(aws sts get-caller-identity --query Account --output text)
export AWS_REGION=ap-south-1
export IMAGE_TAG=$(git rev-parse --short HEAD)   # or "latest"
./scripts/build-and-push.sh
```

Check ECR scan findings in the AWS Console (ECR → `ecommerce/<service>`).

## Step 3 — Connect kubectl & install NGINX Ingress

```bash
aws eks update-kubeconfig --region ap-south-1 --name ecommerce-eks
kubectl get nodes     # both nodes should be Ready

helm repo add ingress-nginx https://kubernetes.github.io/ingress-nginx
helm repo update
helm install ingress-nginx ingress-nginx/ingress-nginx \
  --namespace ingress-nginx --create-namespace
```

## Step 4 — Fill in Helm values and deploy

Edit `helm/ecommerce/values.yaml`: set the 5 `image.repository` values
(from `terraform output ecr_repository_urls`), `image.tag`, and the
`secrets:` passwords. Then:

```bash
helm lint helm/ecommerce
helm template ecommerce helm/ecommerce | head -50   # dry-run render
helm install ecommerce helm/ecommerce \
  --namespace ecommerce --create-namespace

kubectl get pods,svc,ingress -n ecommerce
kubectl rollout status deployment/ui -n ecommerce
```

Wait 2–3 minutes for the load balancer, then:

```bash
INGRESS_HOST=$(kubectl get ingress ecommerce -n ecommerce \
  -o jsonpath='{.status.loadBalancer.ingress[0].hostname}')
echo "http://${INGRESS_HOST}"
curl http://${INGRESS_HOST}/health
curl http://${INGRESS_HOST}/api/catalog/products
curl http://${INGRESS_HOST}/api/catalog/health    # mysql: connected
curl http://${INGRESS_HOST}/api/checkout/health   # redis: connected
curl -X POST http://${INGRESS_HOST}/api/cart/items \
  -H 'Content-Type: application/json' -d '{"productId":1,"quantity":2}'
```

Open `http://${INGRESS_HOST}` in a browser — that's your portfolio screenshot.

> **Plain-kubectl alternative:** `k8s/` contains namespace/ingress/MySQL/Redis
> manifests if you want to see the raw YAML. Use Helm **or** plain manifests
> for a given resource, not both.

## Step 5 — GitOps with ArgoCD (optional but recommended)

```bash
kubectl create namespace argocd
kubectl apply -n argocd -f https://raw.githubusercontent.com/argoproj/argo-cd/stable/manifests/install.yaml
kubectl -n argocd rollout status deployment/argocd-server
```

Edit `argocd/application.yaml` → set `repoURL` to your GitHub repo, push
this project to GitHub, then:

```bash
kubectl apply -f argocd/application.yaml
# ArgoCD now auto-syncs the Helm chart from Git (prune + selfHeal on).
# From here, deploy = commit a new image tag to values.yaml.
```

> If you already deployed with `helm install` in Step 4, either uninstall
> that release first (`helm uninstall ecommerce -n ecommerce`) or let
> ArgoCD adopt the same resources — don't manage one app with both tools.

ArgoCD UI (optional): `kubectl port-forward svc/argocd-server -n argocd 8080:443`,
user `admin`, password from
`kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d`.

## Step 6 — CI/CD (GitHub Actions)

`.github/workflows/ci.yml` runs on every push/PR: builds all 5 images and
**Trivy-scans** them (fails on fixable CRITICAL/HIGH). On push to `main`,
if you set the `AWS_ROLE_ARN` repo variable, it also pushes to ECR using
**OIDC federation** — no AWS access keys stored in GitHub. Create the IAM
role with a trust policy for `token.actions.githubusercontent.com` scoped
to your repo, with ECR push permissions only.

## Step 7 — Verify like a DevSecOps engineer

```bash
kubectl get pods -n ecommerce                     # all Running, 2 replicas each
kubectl describe pod -n ecommerce -l app=catalog  # probes, limits, non-root
aws ecr describe-image-scan-findings \
  --repository-name ecommerce/catalog --image-id imageTag=$IMAGE_TAG
```

## Step 8 — DESTROY EVERYTHING (stop the billing!)

```bash
helm uninstall ecommerce -n ecommerce            # if Helm-deployed
kubectl delete -f argocd/application.yaml        # if ArgoCD-deployed
helm uninstall ingress-nginx -n ingress-nginx    # deletes the load balancer
# Wait ~2 min for the LB to disappear, then:
cd terraform
terraform destroy                                # type "yes"
```

Then **verify in the AWS Console**: EKS (no clusters), VPC (no NAT
gateways), EC2 → Load Balancers (empty). ECR images are deleted with the
repos only if empty — if destroy complains, delete images first or add
`force_delete = true` to the ECR resource.

---

## Security practices in this project

- **Private subnets** for nodes; only the load balancer is public.
- **Non-root containers**, `allowPrivilegeEscalation: false`, all Linux
  capabilities dropped, `RuntimeDefault` seccomp, multi-stage builds with
  slim/Alpine runtimes (small attack surface).
- **ECR scan-on-push** + **Trivy in CI** gating on CRITICAL/HIGH.
- **No hardcoded secrets or account IDs** — env vars, Kubernetes Secrets,
  placeholders, and a documented path to AWS Secrets Manager + External Secrets.
- **OIDC for CI** instead of long-lived AWS access keys.
- Resource **requests/limits** and **liveness/readiness probes** on every service.
- ECR **lifecycle policy** (keep last 10 images) and encrypted repositories.

## Production upgrades (roadmap / interview talking points)

- RDS for MySQL + ElastiCache for Redis instead of in-cluster pods
  (flip `mysql.enabled`/`redis.enabled` off, point env vars at AWS endpoints).
- AWS Load Balancer Controller + ACM certificate + Route 53 for HTTPS on a real domain.
- External Secrets Operator syncing AWS Secrets Manager; IRSA for pod-level AWS permissions.
- Horizontal Pod Autoscaler + Cluster Autoscaler/Karpenter; PodDisruptionBudgets.
- Prometheus + Grafana (kube-prometheus-stack), centralized logging (Fluent Bit → CloudWatch/OpenSearch).
- Remote Terraform state (S3 + DynamoDB locking) — template is in `terraform/versions.tf`.
- Restrict the EKS public endpoint (`public_access_cidrs`) or go private-only with a bastion/VPN.

## Troubleshooting

| Symptom | Likely cause / fix |
|---|---|
| Pods `ImagePullBackOff` | Wrong account ID/tag in `values.yaml`, or image not pushed — check `terraform output` + ECR console |
| Ingress has no ADDRESS | Ingress controller not installed, or LB still provisioning — `kubectl get svc -n ingress-nginx` |
| `catalog` health shows `mysql: disconnected` | MySQL pod not ready yet — `kubectl logs -n ecommerce deploy/mysql` |
| Nodes not joining | NAT/subnet issue — nodes need egress to ECR/EKS endpoints via NAT |
| `terraform destroy` hangs on VPC | Load balancer still exists — uninstall ingress-nginx first, wait, retry |

---

*Author: Jinesh Kumar Behera · Stack: AWS EKS · Terraform · Helm · ArgoCD ·
Docker · ECR · GitHub Actions · Trivy · Java · Go · Node.js · MySQL · Redis*
