# Deploy on Oracle Cloud Always Free (app + MySQL + HTTPS)

You need: an Oracle Cloud account (a card is required for identity checks), a free DuckDNS name, and your repo on GitHub.

## 1. Create the server
1. Sign up at cloud.oracle.com and pick a home region close to you. You can't change it later.
2. **Compute -> Instances -> Create instance.**
   - Image: **Ubuntu 22.04** (or 24.04).
   - Shape: **Ampere (VM.Standard.A1.Flex)**, 2 OCPUs and 12 GB RAM is plenty. If A1 is "out of capacity", retry later or pick the AMD micro shape (1 GB RAM: add swap, see Troubleshooting).
   - Networking: keep "assign a public IPv4 address".
   - SSH keys: let Oracle generate a pair and **download the private key**. Keep it safe.
3. Note the instance's **public IP**.

## 2. Open ports 80 and 443 (two places)
1. Oracle console: instance -> subnet -> **Security List** -> **Add Ingress Rules**: source `0.0.0.0/0`, TCP, destination ports `80` and another rule for `443`.
2. On the server (step 4) you also open them in the Ubuntu firewall.

## 3. Get a free domain
1. Go to duckdns.org, sign in, create a subdomain, e.g. `priyani-wallet`, and set its IP to the server's public IP.
2. Your domain is now `priyani-wallet.duckdns.org`.

## 4. Set up the server
From your PC (PowerShell), connect:

    ssh -i C:\path\to\private.key ubuntu@YOUR_PUBLIC_IP

Then on the server:

    sudo apt update && sudo apt install -y docker.io docker-compose-v2 git
    sudo usermod -aG docker $USER && newgrp docker
    sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80 -j ACCEPT
    sudo iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
    sudo netfilter-persistent save 2>/dev/null || (sudo apt install -y iptables-persistent && sudo netfilter-persistent save)

## 5. Get the code and configure secrets
    git clone https://github.com/priyani-raj/walletupi.git
    cd walletupi
    cp deploy/.env.example deploy/.env
    nano deploy/.env

Fill in `DOMAIN`, `DB_ROOT_PASSWORD` and `JWT_SECRET`. Generate random values with:

    openssl rand -base64 48

Use a different value for each. Save in nano with Ctrl+O, Enter, Ctrl+X.

## 6. Start it
    docker compose -f deploy/docker-compose.server.yml --env-file deploy/.env up -d --build

The first build takes several minutes. Watch the app start:

    docker compose -f deploy/docker-compose.server.yml logs -f api

You want to see Flyway migrations and "Started WalletApplication". Then open `https://YOUR_DOMAIN`.

## Updating later
    cd walletupi && git pull
    docker compose -f deploy/docker-compose.server.yml --env-file deploy/.env up -d --build

## Backups (do this once)
    docker compose -f deploy/docker-compose.server.yml exec db sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" wallet' > backup.sql

## Troubleshooting
- Browser can't connect: check both firewalls (step 2) and that the DuckDNS IP matches the server IP.
- Certificate errors: ports 80 and 443 must be reachable, and DOMAIN must match exactly. `docker compose ... logs caddy`.
- Out of memory on a 1 GB server: `sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile`.
- Oracle may reclaim idle Always Free instances. Log in and use it now and then, and keep your backup.
