#!/usr/bin/env bash
set -euo pipefail

SUBSCRIPTION_ID="${AZURE_SUBSCRIPTION_ID:-b4f04625-b6fc-4d96-87e8-dde8c71e3ec8}"
LOCATION="${AZURE_LOCATION:-switzerlandnorth}"
RESOURCE_GROUP="${AZURE_RESOURCE_GROUP:-rg-photoalbum-hacker018}"
DEPLOYMENT_NAME="photoalbum-$(date +%Y%m%d%H%M%S)"
PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

az account set --subscription "$SUBSCRIPTION_ID"
az group create --name "$RESOURCE_GROUP" --location "$LOCATION" --output none

DEPLOYMENT_PRINCIPAL_OBJECT_ID="$(az ad signed-in-user show --query id --output tsv)"
POSTGRES_ADMIN_PASSWORD="$(openssl rand -base64 36 | tr -d '/+=' | cut -c1-30)Aa1!"
APP_ADMIN_PASSWORD="$(openssl rand -base64 36 | tr -d '/+=' | cut -c1-30)Aa1!"

az deployment group create \
  --resource-group "$RESOURCE_GROUP" \
  --name "$DEPLOYMENT_NAME" \
  --template-file "$PROJECT_ROOT/infra/main.bicep" \
  --parameters "$PROJECT_ROOT/infra/main.parameters.json" \
  --parameters postgresAdminPassword="$POSTGRES_ADMIN_PASSWORD" \
               deploymentPrincipalObjectId="$DEPLOYMENT_PRINCIPAL_OBJECT_ID" \
  --output none

output() {
  az deployment group show \
    --resource-group "$RESOURCE_GROUP" \
    --name "$DEPLOYMENT_NAME" \
    --query "properties.outputs.$1.value" \
    --output tsv
}

WEB_APP_NAME="$(output webAppName)"
WEB_APP_ID="$(output webAppId)"
WEB_APP_URL="$(output webAppUrl)"
REGISTRY_NAME="$(output registryName)"
POSTGRES_SERVER_NAME="$(output postgresServerName)"
POSTGRES_DATABASE_NAME="$(output postgresDatabaseName)"
KEY_VAULT_NAME="$(output keyVaultName)"
IDENTITY_CLIENT_ID="$(output managedIdentityClientId)"

az acr build \
  --registry "$REGISTRY_NAME" \
  --image "photoalbum-java:latest" \
  "$PROJECT_ROOT"

az extension add --name serviceconnector-passwordless --upgrade --yes

SIGNED_IN_USER="$(az account show --query user.name --output tsv)"
az postgres flexible-server microsoft-entra-admin create \
  --resource-group "$RESOURCE_GROUP" \
  --server-name "$POSTGRES_SERVER_NAME" \
  --display-name "$SIGNED_IN_USER" \
  --object-id "$DEPLOYMENT_PRINCIPAL_OBJECT_ID" \
  --type User

az webapp connection create postgres-flexible \
  --connection photoalbum_postgres \
  --user-identity client-id="$IDENTITY_CLIENT_ID" subs-id="$SUBSCRIPTION_ID" \
  --source-id "$WEB_APP_ID" \
  --tg "$RESOURCE_GROUP" \
  --server "$POSTGRES_SERVER_NAME" \
  --database "$POSTGRES_DATABASE_NAME" \
  --client-type springBoot \
  --yes

for attempt in {1..12}; do
  if az keyvault secret set \
    --vault-name "$KEY_VAULT_NAME" \
    --name app-admin-password \
    --value "$APP_ADMIN_PASSWORD" \
    --output none 2>/dev/null; then
    break
  fi
  if [[ "$attempt" == "12" ]]; then
    echo "Key Vault role assignment did not become available in time." >&2
    exit 1
  fi
  sleep 10
done

az webapp restart --resource-group "$RESOURCE_GROUP" --name "$WEB_APP_NAME"

echo "Deployment submitted successfully."
echo "Resource group: $RESOURCE_GROUP"
echo "Application URL: $WEB_APP_URL"
