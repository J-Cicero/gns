# Guide de Déploiement en Production — GNS Backend

Ce document décrit l'architecture de production, la préparation du VPS Ubuntu 24.04 LTS, le premier déploiement manuel contrôlé et le pipeline CI/CD automatique pour le backend **GNS** (`J-Cicero/gns`).

---

## 1. Architecture de production

- **Backend** : Java 17 / Spring Boot `3.4.0` (`gns-backend`), exposé uniquement sur l'interface locale du VPS `127.0.0.1:18080` (port interne `8080`, context-path `/api`).
- **Base de données** : PostgreSQL `16-alpine` dédié (`gns-db`), stocké dans le volume persistant `gns_pgdata`. **Aucun port PostgreSQL n'est publié sur l'hôte.**
- **Réseau Docker** : réseau bridge privé dédié `gns-network` (projet Docker Compose `gns`).
- **Frontends** : hébergés séparément sur Vercel (`https://studcash-front.vercel.app`, `https://gns-mobile.vercel.app`, `https://gns-mobile-merchant-nfnw.vercel.app`).
- **Isolation** : aucune dépendance ni interaction avec les autres applications du VPS (*Nitch-CORP*, *Titan Hissa*, *Titan Educ*).

```text
Internet (HTTPS)
   │
   ▼ (futur domaine API + Certbot)
Nginx (hôte VPS) ──► 127.0.0.1:18080 ──► [ gns-backend :8080 ]
                                                  │
                                          (réseau gns-network)
                                                  ▼
                                         [ gns-db :5432 ] ──► volume gns_pgdata
```

---

## 2. Prérequis sur le VPS

- Ubuntu 24.04 LTS avec Docker Engine et Docker Compose v2 (`docker compose`).
- Utilisateur de déploiement `jude` membre du groupe `docker` (`sudo usermod -aG docker jude`).
- Répertoire `/opt/apps/gns` appartenant à `jude:jude`.
- `curl`, `rsync` et `iproute2` (`ss`) installés.
- Port `18080` libre sur `127.0.0.1`.

---

## 3. Variables d'environnement (`.env`)

Le fichier `/opt/apps/gns/.env` est créé uniquement sur le VPS à partir de `.env.example` et **ne doit jamais être versionné**.

| Variable | Rôle | Obligatoire | Exemple / Défaut |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Profil Spring actif | Oui | `prod` |
| `PORT` | Port HTTP interne du conteneur | Non | `8080` |
| `GNS_HOST_PORT` | Port hôte lié à `127.0.0.1` | Non | `18080` |
| `PGHOST` | Nom du service PostgreSQL Docker | Oui | `gns-db` |
| `PGPORT` | Port interne PostgreSQL | Non | `5432` |
| `PGDATABASE` | Nom de la base dédiée | Oui | `gns_db` |
| `PGUSER` | Utilisateur PostgreSQL dédié | Oui | `gns_user` |
| `PGPASSWORD` | Mot de passe PostgreSQL fort | **Oui** | *(secret à générer)* |
| `PGSSLMODE` | Mode SSL JDBC | Non | `disable` (réseau Docker privé) |
| `FRONTEND_URL` | Origines CORS Vercel (séparées par virgules) | Oui | `https://studcash-front.vercel.app,https://gns-mobile.vercel.app,https://gns-mobile-merchant-nfnw.vercel.app` |
| `JWT_SECRET` | Secret HMAC-SHA256 JWT (>= 32 caractères) | **Oui** | *(secret `openssl rand -base64 48`)* |
| `JWT_EXPIRATION_MS` | Expiration JWT (ms) | Non | `86400000` |
| `GNS_ADMIN_EMAIL` | Email du premier admin GNS (créé si aucun `ADMIN_GNS` n'existe) | Oui (1er démarrage) | *(email admin)* |
| `GNS_ADMIN_PASSWORD` | Mot de passe du premier admin GNS | Oui (1er démarrage) | *(secret)* |
| `MAIL_HOST` | Hôte SMTP | Non | `smtp.gmail.com` |
| `MAIL_PORT` | Port SMTP | Non | `587` |
| `MAIL_USERNAME` | Compte SMTP | Oui (emails) | *(email)* |
| `MAIL_PASSWORD` | Mot de passe d'application SMTP | Oui (emails) | *(secret)* |
| `GEMINI_API_KEY` | Clé API Google Gemini (OCR) | Oui (OCR) | *(secret)* |
| `GEMINI_MODEL` | Modèle Gemini | Non | `gemini-2.0-flash` |
| `CLOUDINARY_CLOUD_NAME` | Cloud name Cloudinary | Oui (uploads) | *(nom cloud)* |
| `CLOUDINARY_API_KEY` | Clé API Cloudinary | Oui (uploads) | *(clé)* |
| `CLOUDINARY_API_SECRET` | Secret API Cloudinary | Oui (uploads) | *(secret)* |

> **Note sur les migrations** : GNS n'utilise actuellement ni Flyway ni Liquibase. Le schéma est géré par Hibernate (`spring.jpa.hibernate.ddl-auto=update`), les paramètres initiaux par `ParametresDataInitializer` et le premier compte `ADMIN_GNS` par `AdminDataInitializer` (via `GNS_ADMIN_EMAIL` / `GNS_ADMIN_PASSWORD`).

---

## 4. Préparation initiale du VPS

Exécuter sur le VPS en tant que `jude` (ou via `sudo` pour créer le dossier) :

```bash
# 1. Vérifier que le port 18080 est libre (ne doit rien retourner)
ss -ltn | grep ':18080' || echo "Port 18080 libre"

# 2. Créer le répertoire de déploiement
sudo mkdir -p /opt/apps/gns
sudo chown -R jude:jude /opt/apps/gns
```

---

## 5. Configuration des secrets GitHub Actions

Dans le dépôt GitHub `J-Cicero/gns` → **Settings → Secrets and variables → Actions**, créer :

| Secret | Description |
|---|---|
| `VPS_HOST` | Adresse IP ou nom d'hôte du VPS Contabo |
| `VPS_USER` | Utilisateur SSH (`jude`) |
| `VPS_SSH_KEY` | Clé privée SSH dédiée au déploiement (sans passphrase) |
| `VPS_SSH_KNOWN_HOSTS` | Empreinte SSH du VPS (`ssh-keyscan -H <VPS_HOST>`) |
| `VPS_SSH_PORT` | *(Optionnel)* Port SSH si différent de `22` |

---

## 6. Premier déploiement manuel contrôlé

1. Copier les fichiers du projet dans `/opt/apps/gns` (via `rsync` ou un premier push après préparation du `.env`).
2. Créer et sécuriser `.env` sur le VPS :
   ```bash
   cd /opt/apps/gns
   cp .env.example .env
   nano .env   # Renseigner PGPASSWORD, JWT_SECRET, MAIL_*, GEMINI_*, CLOUDINARY_*
   chmod 600 .env
   ```
3. Lancer le déploiement contrôlé :
   ```bash
   chmod +x /opt/apps/gns/deploy.sh
   /opt/apps/gns/deploy.sh
   ```
4. Vérifier la santé :
   ```bash
   curl -fsS http://127.0.0.1:18080/api/public/system-status
   ```

---

## 7. Fonctionnement du pipeline CI/CD (`.github/workflows/deploy.yml`)

- **Déclenchement** : exclusivement sur `push` vers `main` (`concurrency` empêche deux déploiements simultanés).
- **Job `verify`** : démarre un service `postgres:16-alpine`, configure Java 17, exécute `./mvnw test -B` et `./mvnw package -DskipTests -B`. En cas d'échec, le déploiement est annulé.
- **Job `deploy`** : vérifie l'identité du VPS via `VPS_SSH_KNOWN_HOSTS` (`StrictHostKeyChecking=yes`), synchronise les fichiers nécessaires via `rsync -az` (en excluant `.env` et sans `--delete`, sans nécessiter d'accès GitHub depuis le VPS), puis exécute `/opt/apps/gns/deploy.sh`.

---

## 8. Nginx et HTTPS

Nginx et HTTPS sont déjà configurés et actifs sur le VPS pour rediriger le trafic vers `127.0.0.1:18080`. Ne pas modifier les configurations Nginx existantes ni relancer `certbot`.

---

## 9. Logs, santé, sauvegarde et rollback

### Logs et statut
```bash
docker compose -p gns ps
docker compose -p gns logs -f --tail=100 gns-backend
docker compose -p gns logs -f --tail=50 gns-db
curl -fsS http://127.0.0.1:18080/api/public/system-status
```

### Sauvegarde et restauration PostgreSQL
```bash
# Sauvegarde
docker compose -p gns exec -T gns-db pg_dump -U "$PGUSER" -d "$PGDATABASE" > "/opt/apps/gns/backup_$(date +%F_%H%M).sql"

# Restauration
cat backup_YYYY-MM-DD_HHMM.sql | docker compose -p gns exec -T gns-db psql -U "$PGUSER" -d "$PGDATABASE"
```

### Rollback
`deploy.sh` sauvegarde automatiquement l'image précédente sous `gns-backend:previous` avant chaque build et restaure cette image si le healthcheck échoue, sans jamais toucher au volume `gns_pgdata`.

Rollback manuel si besoin :
```bash
cd /opt/apps/gns
docker tag gns-backend:previous gns-backend:latest
docker compose -p gns up -d --no-deps --no-build gns-backend
```

---

## 10. Résolution des erreurs fréquentes

- **Port `18080` déjà utilisé** : changer `GNS_HOST_PORT` dans `/opt/apps/gns/.env` et adapter la configuration reverse proxy Nginx si nécessaire.
- **`WeakKeyException` au démarrage** : `JWT_SECRET` fait moins de 32 caractères dans `.env`.
- **Échec connexion PostgreSQL (`sslmode`)** : vérifier `PGHOST=gns-db` et `PGSSLMODE=disable` dans `.env`.
- **Erreur CORS depuis Vercel** : vérifier que `FRONTEND_URL` dans `.env` contient exactement les origines HTTPS sans slash final.
