# Deploying to the prod server

The app runs as a Docker Compose stack (`app` + its own `postgres:18`) in `~/biorxiv-service` on the server that also runs reminder-bot. The two stacks are independent: separate directories, compose projects, networks, volumes, deploy keys and backups. The server needs Docker with the compose plugin and SSH logins by key only (see reminder-bot's `deploy/SERVER_SETUP.txt`).

`SERVER_IP` and `konst` below stand for the server address and login user. The repo is public, so the address is kept out of it and lives only in the `DEPLOY_TARGET` secret.

## How it works

```
push to main
  └─ .github/workflows/docker-publish.yml
       ├─ test     ci.yml: ./mvnw verify (all tests, Testcontainers)
       ├─ publish  build the Dockerfile, push ghcr.io/biorxiv-feed/biorxiv-service:latest and :sha-<short>
       └─ deploy   ssh with the deploy key
                     └─ the server's authorized_keys forces ~/biorxiv-service/deploy.sh:
                          docker compose pull --quiet app
                          docker compose up -d
                          docker image prune -f
```

- The deploy key can **only** run `deploy.sh`. Its `authorized_keys` entry has `command="…/deploy.sh",restrict`, so whatever command the client sends is ignored, and it gets no shell, PTY or port forwarding.
- The host key is pinned in `DEPLOY_KNOWN_HOSTS` and checked with `StrictHostKeyChecking=yes`.
- Runs queue (`cancel-in-progress: false`), so a deploy is never cut off halfway through.
- Nothing publishes a port. Postgres is reached only on the compose network, because Docker would bypass ufw. Port 8080 inside the container serves only `/actuator/health`, for the container healthcheck.

## Memory (1 GB server, shared)

| Container | Limit | Notes |
|---|---|---|
| reminder-bot `bot` | 512m | unchanged |
| reminder-bot `db` (Postgres 14) | none | |
| biorxiv `app` | 448m | heap = 50% (≈224m); peak RSS ≈340m during a fetch, Serial GC, 512k thread stacks |
| biorxiv `db` (Postgres 18) | 160m | `shared_buffers=32MB`, `max_connections=20` |

The limits add up to more than 1 GB, so the server needs a **swap file** (step 1; the server already has 2 GB). Check that nothing gets killed: `free -m`, `docker stats --no-stream`, `sudo dmesg | grep -i oom`.

## One-time setup

### 1. Swap (server)

```bash
sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/99-swappiness.conf && sudo sysctl --system
free -m    # Swap: 2047 total
```

Skip this step if `free -m` already shows swap.

### 2. Files (PC, from the repo folder, then server)

```cmd
ssh konst@SERVER_IP "mkdir -p ~/biorxiv-service ~/backups"
scp docker-compose.prod.yaml .env.prod.example konst@SERVER_IP:biorxiv-service/
scp deploy\deploy.sh deploy\backup.sh konst@SERVER_IP:biorxiv-service/
```

On the server:

```bash
cd ~/biorxiv-service
mv .env.prod.example .env && chmod 600 .env
chmod 700 deploy.sh backup.sh
sed -i 's/\r$//' deploy.sh backup.sh   # strip Windows line endings, if the copies have any
openssl rand -hex 32          # paste as DB_PASSWORD
nano .env                     # TELEGRAM_BOT_PROD_TOKEN, DB_PASSWORD
```

Copy the files with `scp`. Pasting a heredoc into the SSH terminal can lose its line breaks.

### 3. Image access

The repo is public, but a new GHCR package can start out **private**. After the first `publish` job, open the org's Packages tab → `biorxiv-service` → *Package settings*, and check the visibility:

- **Public:** the server pulls without logging in.
- **Private:** the server's `docker login ghcr.io` token (made for reminder-bot) needs `read:packages` for the Biorxiv-Feed org too. A classic PAT covers all your orgs; a fine-grained one may not. Test with `docker pull ghcr.io/biorxiv-feed/biorxiv-service:latest`.

### 4. First start (server)

```bash
cd ~/biorxiv-service && ./deploy.sh
docker compose -f docker-compose.prod.yaml ps        # app and db: (healthy) after ~1-2 min
docker compose -f docker-compose.prod.yaml logs -f app
```

Stop any local run that uses the **prod** bot first. Only one process may long-poll a bot, and Telegram answers the others with 409 Conflict.

### 5. Deploy key (PC, then server)

Use a separate key from reminder-bot's, so each one can be revoked on its own:

```cmd
ssh-keygen -t ed25519 -f "%USERPROFILE%\.ssh\biorxiv_deploy" -N "" -C biorxiv-github-deploy
type "%USERPROFILE%\.ssh\biorxiv_deploy.pub"
```

On the server, `nano ~/.ssh/authorized_keys` and add one line at the end. Keep the existing lines:

```
command="/home/konst/biorxiv-service/deploy.sh",restrict ssh-ed25519 AAAA... biorxiv-github-deploy
```

Test it from the PC: `ssh -i "%USERPROFILE%\.ssh\biorxiv_deploy" konst@SERVER_IP`. Expect `PTY allocation request failed`, then the `deploy started …` / `deploy finished …` output.

### 6. GitHub secrets

Go to Repo → **Settings** → **Environments** → **New environment** `production` → **Add environment secret**:

| Secret | Value |
|---|---|
| `DEPLOY_TARGET` | `konst@SERVER_IP` |
| `DEPLOY_SSH_KEY` | `type "%USERPROFILE%\.ssh\biorxiv_deploy"`, including the BEGIN/END lines |
| `DEPLOY_KNOWN_HOSTS` | output of `ssh konst@SERVER_IP "echo SERVER_IP $(cut -d' ' -f1,2 /etc/ssh/ssh_host_ed25519_key.pub)"` |

### 7. Backups (server)

Run `crontab -e` and add the line below. It runs 30 minutes after reminder-bot's backup:

```
30 3 * * * /home/konst/biorxiv-service/backup.sh >> /home/konst/backups/biorxiv-backup.log 2>&1
```

To restore: `gunzip -c ~/backups/biorxiv_<date>.sql.gz | docker compose -f docker-compose.prod.yaml exec -T db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'` into an empty database.

### 8. Database access from the PC (optional)

`db` is published on the server's loopback only (`127.0.0.1:5433` in `docker-compose.prod.yaml`), so it is reachable through SSH and not from the internet. Never publish it without `127.0.0.1`: Docker bypasses ufw.

Create a read-only role once (server):

```bash
cd ~/biorxiv-service
openssl rand -hex 24          # the role's password: keep it in a password manager, never in the repo
docker compose -f docker-compose.prod.yaml exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

```sql
CREATE ROLE biorxiv_ro LOGIN;
\password biorxiv_ro
GRANT CONNECT ON DATABASE biorxiv TO biorxiv_ro;
GRANT USAGE ON SCHEMA public TO biorxiv_ro;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO biorxiv_ro;
ALTER DEFAULT PRIVILEGES FOR ROLE biorxiv IN SCHEMA public GRANT SELECT ON TABLES TO biorxiv_ro;
ALTER ROLE biorxiv_ro SET default_transaction_read_only = on;
\q
```

The default privileges make tables from later Flyway migrations (which run as `biorxiv`) readable too.

IntelliJ IDEA: Database → `+` → Data Source → PostgreSQL.
- **General:** host `localhost`, port `5433`, database `biorxiv`, user `biorxiv_ro`.
- **SSH/SSL:** tick **Use SSH tunnel**: host `SERVER_IP`, port 22, user `konst`, auth **Key pair** with your usual login key. Not the `biorxiv_deploy` key: its `restrict` turns off port forwarding, and its forced command would run a deploy.
- **Options:** tick **Read-only**.

Without IDEA's tunnel, keep `ssh -N -L 5433:127.0.0.1:5433 konst@SERVER_IP` open (PC, cmd) and connect to `localhost:5433`.

For a quick look on the server, there is no need for the tunnel: `docker compose -f docker-compose.prod.yaml exec db sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'`.

## Day-to-day

- **Deploy:** merge to `main`. To redeploy without a change, use Actions → *Publish and deploy* → **Run workflow**, or run `~/biorxiv-service/deploy.sh` on the server.
- **Check:** look at the `deploy` job log; on the server, run `docker compose -f docker-compose.prod.yaml ps` or `logs --tail 200 app`. Logs are plain text, rotated by Docker (3 × 10 MB per container).
- **Roll back / pause auto-deploy:** set `APP_TAG=sha-<short>` in `~/biorxiv-service/.env`, then run `./deploy.sh`. Later deploys keep that tag until you remove the line.
- **Migrations:** every merge goes live at once, and a rollback does not undo Flyway migrations, so keep them backward compatible.
- **Change a config value or secret:** edit `.env`, then run `docker compose -f docker-compose.prod.yaml up -d` (compose recreates `app`).
- **`deploy.sh`, `backup.sh` or `docker-compose.prod.yaml` changed in the repo:** copy them again with `scp`. The server doesn't update them by itself.

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| `app` restarts in a loop, `docker inspect` shows `OOMKilled: true` | raise `mem_limit` for `app` and check the swap (`free -m`) |
| `app` stays `(unhealthy)` | `logs app`; usually the DB is unreachable or the password changed after the volume was created (Postgres applies `.env` credentials only on first start) |
| `409 Conflict` from Telegram in the logs | another process polls the prod bot |
| `pull access denied` / `unauthorized` | package is private and the server's ghcr login can't read it (step 3) |
| `Permission denied (publickey)` in the job | `DEPLOY_SSH_KEY` is incomplete, or the `authorized_keys` line is broken |
| `Host key verification failed` | `DEPLOY_KNOWN_HOSTS` is wrong, or the server was reinstalled |
| `Connection timed out` | server down, or fail2ban blocked the runner: `sudo fail2ban-client status sshd` |
