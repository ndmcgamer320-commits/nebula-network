# Nebula Network South Asia migration

This one-time workflow mirrors the original `nebula-network` Git repository into `nebula-network-south_asia`.

It transfers all Git branches, tags, commit history, source code, workflow files, scripts, configuration, and the `server-backup` branch containing the saved world snapshot. The destination must be empty; the workflow refuses to overwrite an existing destination.

## One-time setup

1. Create a **fine-grained personal access token** at https://github.com/settings/personal-access-tokens/new.
2. Choose the same account as the resource owner.
3. Under repository access, select **Only select repositories** and choose `nebula-network-south_asia`.
4. Grant **Contents: Read and write**. Keep other permissions at their defaults.
5. In the original `nebula-network` repository, open **Settings → Secrets and variables → Actions → New repository secret**.
6. Name the secret `SOUTH_ASIA_MIGRATION_TOKEN` and paste the token. Do not share the token in chat or commit it to a file.
7. Open **Actions → Migrate Nebula to South Asia → Run workflow** in the original repository.

The workflow verifies all branch heads after pushing. It does not delete or modify the original repository.

## Items that Git does not migrate

GitHub repository secrets, variables, Actions caches, environment approvals, branch protection/rulesets, Pages settings, and past Actions run logs are stored separately from Git and must be configured again in the destination.

The original server workflow references these repository secrets:

- `PLAYIT_SECRET`
- `AUTHME_BACKUP_KEY`

Recreate them in the destination repository's **Settings → Secrets and variables → Actions** using the original values. GitHub does not reveal existing secret values, so do not delete the original repository or its secrets until the new repository is verified.

## After migration

- Confirm that `main`, `server-backup`, `feature/mobhunt-full-upgrade`, and `fix/arena-save-duel-kits` appear in the destination.
- Open the destination's **Actions** tab and check the validation workflows.
- Review the README and workflow references for repository-specific URLs before using them.

The original repository remains unchanged as a fallback.
