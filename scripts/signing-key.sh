#!/usr/bin/env bash
# Makes the key that signs this repository's apps and hands it to GitHub Actions. Run it once per copy.
#
# The key stays in ~/.healthy-alice, outside any repository. Back that folder up: a phone installs an update
# only when it is signed with the same key, so a lost key means removing the app and its memory.
set -euo pipefail

# Named by `origin`, never left to gh: in a copy that also knows `upstream`, gh would choose that one.
origin=$(git -C "$(dirname "$0")" remote get-url origin)
repo=$(gh repo view "$origin" --json nameWithOwner --jq .nameWithOwner)
public=$(gh repo view "$origin" --json visibility --jq '.visibility == "PUBLIC"')
folder="$HOME/.healthy-alice/$repo"
keystore="$folder/release.jks"

if [ -e "$keystore" ]; then
  echo "A key for $repo is already here: $keystore"
  echo "Handing the same one to GitHub again."
  KEYSTORE_PASSWORD=$(cat "$folder/password")
else
  umask 077
  mkdir -p "$folder"
  KEYSTORE_PASSWORD=$(openssl rand -hex 24)
  printf '%s' "$KEYSTORE_PASSWORD" > "$folder/password"
  export KEYSTORE_PASSWORD
  keytool -genkeypair -keystore "$keystore" -storepass:env KEYSTORE_PASSWORD -alias healthy-alice \
    -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=healthy-alice"
fi

# In a public repository anyone may propose a workflow, so the key goes to an environment only main may use.
# A private one on the free plan has no environments, and nobody else can push to it.
target=()
if [ "$public" = true ]; then
  gh api --silent -X PUT "repos/$repo/environments/release" \
    -F "deployment_branch_policy[protected_branches]=false" \
    -F "deployment_branch_policy[custom_branch_policies]=true"
  gh api --silent -X POST "repos/$repo/environments/release/deployment-branch-policies" -f name=main || true
  target=(--env release)
fi
base64 < "$keystore" | gh secret set KEYSTORE_BASE64 --repo "$repo" ${target[@]+"${target[@]}"}
printf '%s' "$KEYSTORE_PASSWORD" | gh secret set KEYSTORE_PASSWORD --repo "$repo" ${target[@]+"${target[@]}"}

echo "Done. Back up $folder, then start the first build:"
echo "  gh workflow run release.yml --repo $repo"
