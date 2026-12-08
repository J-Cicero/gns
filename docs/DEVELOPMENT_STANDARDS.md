# Normes de Développement & Standards Techniques : GNS Backend

Ce document formalise les règles d'ingénierie applicables au backend **GNS (StudCash)**. Il garantit la robustesse du système financier, la cohérence modulaire et l'absence totale de régressions.

---

## 🛠️ 1. Stack & Environnement
- **Langage / Runtime** : Java 17 LTS (avec compatibilité Java 21)
- **Framework** : Spring Boot 3.4.0 & Spring Modulith 1.3.0
- **Base de Données** : PostgreSQL (avec persistance JPA / Hibernate)
- **Build & Dépendances** : Apache Maven (wrapper `./mvnw`)

---

## 🏛️ 2. Architecture Modulaire (Spring Modulith & DDD)

Le backend est structuré en **Monolithe Modulaire** où chaque domaine métier forme un module autonome :
```text
src/main/java/com/backend/gns/
├── core/                  # Transverse : Sécurité, JWT, Exceptions globales, Audits
└── modules/
    ├── identity/          # Gestion des comptes, utilisateurs et rôles
    ├── wallet/            # Portefeuilles et soldes étudiants / marchands
    ├── transaction/       # Flux financiers, débits, crédits, reçus
    └── kyc/               # Vérification d'identité et conformité
```

### Règles d'Invariants & Cloisonnement :
1. **Modules Étanches** : Aucun import de classes internes (`internal/` ou `package-private`) d'un autre module. Les échanges inter-modules se font via des interfaces de service publiques ou des événements (`ApplicationEventPublisher`).
2. **Cloisonnement en 3-Tiers au sein de chaque module** :
   - `domain/` : Entités pures JPA, règles métier inaltérables (ex: solde >= 0, montant > 0).
   - `application/` : Services transactionnels (`@Transactional`), cas d'usage, DTOs immuables.
   - `web/` : Contrôleurs REST exposant l'API sécurisée.

---

## 📏 3. Conventions de Code & Typage Strict

- **DTOs Immuables via les Records Java** :
  - Remplacer systématiquement les classes POJO par des `record` Java pour les requêtes et réponses d'API.
  - Déclarer les contraintes Bean Validation directement sur les composants du record (`@NotBlank`, `@NotNull`, `@Positive`).
- **Gestion du Null** :
  - Utiliser `Optional<T>` pour les retours de méthodes pouvant être absentes.
  - Interdire les retours `null` dans les collections (renvoyer `List.of()` ou `Collections.emptyList()`).
- **Taille & Responsabilité Unique (SRP)** :
  - Les contrôleurs ne contiennent aucune logique métier : ils valident le payload, délèguent au service et retournent un `ResponseEntity`.
  - Si un service dépasse 250 lignes, analyser s'il porte plusieurs cas d'usage et extraire des services spécialisés.

---

## 🛡️ 4. Sécurité & Intégrité Transactionnelle

1. **Transactions Financières Sécurisées** :
   - Toute opération d'écriture touchant un solde ou un statut doit être encapsulée dans une transaction `@Transactional`.
   - Utiliser le verrouillage optimiste (`@Version`) sur les entités de soldes financiers pour éliminer tout risque de double dépense (*race conditions*).
2. **Gestion des Erreurs (RFC 7807)** :
   - Utilisation d'un `@RestControllerAdvice` global produisant des réponses `ProblemDetail`.
   - Aucune exception silencieuse ou swallowée.
3. **Contrôle d'Accès** :
   - Sécurisation stricte de chaque endpoint via `@PreAuthorize("hasRole('...')")`.
   - Zéro secret en dur dans le code (utilisation exclusive des variables d'environnement dans `application.yml`).

---

## 🧪 5. Commandes de Validation Locale

Avant toute validation ou commit :
```powershell
# Vérification de la compilation
./mvnw clean compile -DskipTests

# Exécution de tous les tests unitaires
./mvnw test

# Vérification de l'architecture Modulith (si tests de modules configurés)
./mvnw test -Dtest=*ModulithTests
```
