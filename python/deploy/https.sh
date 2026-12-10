#!/bin/sh
# Optional HTTPS for the browser viewer. Needs /etc/watchz/env with DOMAIN=... and DUCKDNS_TOKEN=... (free duckdns.org name).
. /etc/watchz/env 2>/dev/null
[ -n "$DOMAIN" ] || exit 0
SUB=${DOMAIN%.duckdns.org}
for i in 1 2 3; do curl -fsS "https://www.duckdns.org/update?domains=$SUB&token=$DUCKDNS_TOKEN&ip=" && break; sleep 5; done
sleep 20
apt-get install -y -q certbot >/dev/null 2>&1
certbot certonly --standalone --non-interactive --agree-tos --register-unsafely-without-email -d "$DOMAIN" || exit 1
mkdir -p /etc/watchz/tls
cp /etc/letsencrypt/live/$DOMAIN/fullchain.pem /etc/watchz/tls/cert.pem
cp /etc/letsencrypt/live/$DOMAIN/privkey.pem /etc/watchz/tls/key.pem
chgrp nogroup /etc/watchz/tls/key.pem; chmod 640 /etc/watchz/tls/key.pem
printf 'WZ_WEB_PORT=443\nWZ_CERT=/etc/watchz/tls/cert.pem\nWZ_KEY=/etc/watchz/tls/key.pem\n' > /etc/watchz/web.env
mkdir -p /etc/letsencrypt/renewal-hooks/deploy
cat > /etc/letsencrypt/renewal-hooks/deploy/watchz.sh <<'EOT'
#!/bin/sh
. /etc/watchz/env
cp /etc/letsencrypt/live/$DOMAIN/fullchain.pem /etc/watchz/tls/cert.pem
cp /etc/letsencrypt/live/$DOMAIN/privkey.pem /etc/watchz/tls/key.pem
chgrp nogroup /etc/watchz/tls/key.pem; chmod 640 /etc/watchz/tls/key.pem
systemctl restart watchz-relay
EOT
chmod +x /etc/letsencrypt/renewal-hooks/deploy/watchz.sh
systemctl restart watchz-relay
