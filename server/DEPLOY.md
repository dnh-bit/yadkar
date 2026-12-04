# Deploy (t3.micro / 1GB RAM)

Target: Ubuntu, single Node process, SQLite WAL, Caddy TLS. No Docker required.

## 1) System prep

```bash
sudo apt-get update
sudo apt-get install -y nodejs npm sqlite3 caddy
sudo useradd --system --home /opt/yadkar --shell /usr/sbin/nologin yadkar || true
sudo mkdir -p /opt/yadkar /var/lib/yadkar /var/backups/yadkar
sudo chown -R yadkar:yadkar /opt/yadkar /var/lib/yadkar /var/backups/yadkar
```

## 2) App

```bash
sudo rsync -a --delete server/ /opt/yadkar/server/
cd /opt/yadkar/server
sudo -u yadkar npm ci --omit=dev
```

Create `/etc/yadkar/server.env` (root:root 600):

```env
PORT=8787
HOST=127.0.0.1
YADKAR_DB=/var/lib/yadkar/yadkar.db
YADKAR_ADMIN_TOKEN=change-me-long-random
```

## 3) systemd

Copy `server/deploy/yadkar.service` to `/etc/systemd/system/yadkar.service`, then:

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now yadkar
sudo systemctl status yadkar
```

## 4) Caddy

Copy `server/deploy/Caddyfile.example` to `/etc/caddy/Caddyfile` and set domain. Then:

```bash
sudo systemctl reload caddy
```

## 5) Backup

Install cron:

```bash
sudo install -m 0755 /opt/yadkar/server/deploy/backup-sqlite.sh /usr/local/bin/yadkar-backup
(sudo crontab -l 2>/dev/null; echo '15 3 * * * /usr/local/bin/yadkar-backup /var/lib/yadkar/yadkar.db /var/backups/yadkar 14') | sudo crontab -
```

## 6) Verify

```bash
curl -s http://127.0.0.1:8787/healthz
```

## Notes

- RSS target < 100MB: single process, no Redis/ORM/queue. Node **24+** is required: the server imports `node:sqlite`, which needs the `--experimental-sqlite` flag on Node 22. Avoid large in-memory caches.
- SQLite WAL allows concurrent reads during backup via `sqlite3 .backup`.
- Do final deploy with project manager; this repo only provides code/docs.
