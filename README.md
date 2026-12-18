# EtudeCas3 — Communication synchrone entre microservices

**RestTemplate vs Feign vs WebClient**, avec découverte de services **Eureka** ou **Consul**.

Deux microservices Spring Boot 3.5 / Spring Cloud 2025.0 :

- **service-voiture** (port 8081) expose l'API des voitures. Les données sont en mémoire, avec un délai artificiel de 20 ms.
- **service-client** (port 8082) appelle service-voiture de 3 façons, via le nom logique `service-voiture`.

```
                         ┌───────────────────────────┐
                         │  Eureka :8761  /  Consul :8500  │
                         └──────▲──────────────▲─────┘
                    enregistrement│              │résolution du nom
┌──────────┐  HTTP  ┌───────────┴───┐   GET    ┌┴──────────────────┐
│ JMeter / │ ─────► │ service-client │ ───────► │ service-voiture    │
│ LoadTest │        │ rest│feign│wc  │          │ /api/cars/byClient │
└──────────┘        └───────────────┘          └────────────────────┘
```

## Structure

```
eureka-server/        Serveur Eureka (@EnableEurekaServer)
service-voiture/      GET /api/cars/byClient/{clientId}
service-client/       GET /api/clients/{id}/car/{rest|feign|webclient}
  config/HttpClientsConfig.java   RestTemplate + WebClient @LoadBalanced (pool 500, timeouts 2s/5s)
  service/CarFeignClient.java     interface Feign déclarative
  service/CarService.java         les 3 appels
docker-compose.yml    Consul (UI http://localhost:8500)
load-test/LoadTest.java  générateur de charge (latence, P95, débit, CPU/RAM via Actuator)
jmeter/etudecas3.jmx     plan JMeter paramétrable
scripts/              stack.ps1 (start/stop), bench.sh (partie D), resilience.ps1 (partie F), summarize.py
results/              mesures brutes (CSV) et tableaux
docs/                 capture Eureka
```

## Prérequis

Java 17+ (testé avec Java 21), Maven 3.9, Docker (pour Consul), et JMeter si vous voulez l'utiliser.

## Lancer le projet

### 1. Build

```bash
mvn package                                    # 3 modules en mode Eureka (défaut) + tests
mvn package -Pconsul -pl service-voiture,service-client   # variante Consul
```

Le **profil Maven** choisit la dépendance de découverte : `spring-cloud-starter-netflix-eureka-client` ou `spring-cloud-starter-consul-discovery`. Il active aussi le profil Spring correspondant (`application-eureka.yml` ou `application-consul.yml`). Le code Java est **identique** dans les deux modes.

Sous Windows, `.\scripts\stack.ps1 build` produit les deux variantes dans `dist/eureka` et `dist/consul`.

### 2. Mode URL fixe (tests A1 / A2, sans discovery)

```bash
java -jar service-voiture/target/service-voiture.jar --spring.profiles.active=static
java -jar service-client/target/service-client.jar  --spring.profiles.active=static
curl http://localhost:8081/api/cars/byClient/1
curl http://localhost:8082/api/clients/1/car/rest     # /feign  /webclient
```

En mode `static`, le nom `service-voiture` pointe vers `localhost:8081` via le `SimpleDiscoveryClient`. Les 3 clients gardent donc exactement le même code.

### 3. Mode Eureka (C1)

```powershell
.\scripts\stack.ps1 start eureka     # eureka-server, puis voiture, puis client
```

- UI Eureka : http://localhost:8761. SERVICE-CLIENT et SERVICE-VOITURE y apparaissent en `UP` (voir [docs/eureka-dashboard.png](docs/eureka-dashboard.png)).

### 4. Mode Consul (C2)

```powershell
.\scripts\stack.ps1 start consul     # docker compose up consul + jars dist/consul
```

- UI Consul : http://localhost:8500. Le health check `/actuator/health` est appelé par Consul via `host.docker.internal`.

### 5. Arrêt

```powershell
.\scripts\stack.ps1 stop all
```

## Endpoints

| Service | Endpoint | Rôle |
|---|---|---|
| voiture | `GET /api/cars/byClient/{clientId}` | voiture d'un client (clients 1 à 5) |
| client | `GET /api/clients/{id}/car/rest` | appel via **RestTemplate** `@LoadBalanced` |
| client | `GET /api/clients/{id}/car/feign` | appel via **Feign** (`@FeignClient("service-voiture")`) |
| client | `GET /api/clients/{id}/car/webclient` | appel via **WebClient** `@LoadBalanced` + `block()` |
| les deux | `/actuator/health`, `/actuator/metrics`, `/actuator/prometheus` | supervision |

Réponse :

```json
{"id":10,"marque":"Toyota","modele":"Yaris","annee":2021,"immatriculation":"12345-A-1","clientId":1}
```

Si service-voiture ne répond pas, service-client renvoie un **503** en JSON. Il n'y a volontairement pas de fallback, pour observer le comportement brut.

## Tests de performance (partie D)

```bash
./scripts/bench.sh eureka        # 3 méthodes x {10,50,100,200,500} utilisateurs
python scripts/summarize.py      # tableaux Markdown
```

Le script utilise `load-test/LoadTest.java`, lancé sans build. Chaque utilisateur virtuel enchaîne les requêtes, comme un Thread Group JMeter en boucle. Chaque mesure dure 5 s de chauffe puis 15 s de mesure. Pendant la mesure, l'outil lit `process.cpu.usage` et `jvm.memory.used` des deux services via Actuator.

Avec JMeter :

```bash
jmeter -n -t jmeter/etudecas3.jmx -Jthreads=100 -Jmethod=feign -Jduration=60 -l feign-100.jtl -e -o report-feign-100
```

### Conditions de mesure

Tout tourne sur un seul PC portable Windows 11 (8 cœurs) : les 3 JVM et le générateur de charge (`-Xmx512m` par service). Le délai côté voiture est `Thread.sleep(20)`. Sous Windows, il dure en réalité environ 30 ms, car l'horloge système avance par pas de 15,6 ms. La latence minimale observée est donc d'environ 31 ms. Les trois clients ont les mêmes réglages : pool de 500 connexions, timeout de connexion 2 s, timeout de lecture 5 s.

### Tableau 1 — Latence et débit (Eureka, mesuré)

Chaque case donne la latence moyenne / P95, puis le débit en req/s. **0 % d'erreur sur toutes les mesures.**

| Méthode | 10 | 50 | 100 | 200 | 500 |
|---|---|---|---|---|---|
| RestTemplate | 34.1 / 48.8 ms · **293** | 38.9 / 55.9 ms · **1283** | 55.5 / 100.3 ms · **1794** | 80.8 / 184.1 ms · **2454** | 193.0 / 320.3 ms · **2555** |
| Feign | 32.3 / 37.5 ms · **310** | 35.7 / 52.5 ms · **1396** | 52.1 / 82.7 ms · **1911** | 83.5 / 206.5 ms · **2376** | 182.0 / 317.6 ms · **2703** |
| WebClient | 31.6 / 35.1 ms · **316** | 38.2 / 58.4 ms · **1303** | 56.9 / 115.1 ms · **1749** | 83.2 / 146.9 ms · **2384** | 207.6 / 410.9 ms · **2359** |

Les données brutes sont dans [results/perf-eureka.csv](results/perf-eureka.csv) (P50, P99 et max inclus).

### Tableau 2 — CPU / Mémoire (Eureka, mesuré)

CPU moyen en % de toute la machine ; RAM = mémoire JVM utilisée maximale.

| Méthode | Charge | CPU client | RAM client | CPU voiture | RAM voiture |
|---|---|---|---|---|---|
| RestTemplate | 100 / 200 / 500 | 22 / 30 / 31 % | 297 / 299 / 283 MB | 15 / 20 / 20 % | 259 / 270 / 295 MB |
| Feign | 100 / 200 / 500 | 26 / 32 / 32 % | 292 / 321 / 227 MB | 15 / 19 / 20 % | 252 / 261 / 267 MB |
| WebClient | 100 / 200 / 500 | 28 / 30 / 33 % | 282 / 294 / 305 MB | 14 / 18 / 18 % | 268 / 281 / 296 MB |

### Constat important : la configuration par défaut fausse la comparaison

Une première campagne a été faite **sans régler les pools de connexions** ([results/perf-eureka-pool-par-defaut.csv](results/perf-eureka-pool-par-defaut.csv)) :

| Méthode (défaut) | 10 | 100 | 500 |
|---|---|---|---|
| RestTemplate | 63 ms · 158 req/s | 624 ms · 154 req/s | **3142 ms · 125 req/s** |
| Feign | 33 ms · 303 req/s | 52 ms · 1906 req/s | 191 ms · 2528 req/s · **1,1 % err** |
| WebClient | 32 ms · 312 req/s | 41 ms · 2408 req/s | 156 ms · 3167 req/s |

- **RestTemplate plafonnait à environ 155 req/s.** `eureka-client` ajoute Apache HttpClient 5 au classpath, et Spring Boot le choisit alors automatiquement pour RestTemplate. Son pool par défaut est limité à **5 connexions par route**. Avec un appel d'environ 31 ms, on obtient 5 / 0,031 ≈ 160 req/s, quelle que soit la charge.
- **Feign utilisait `HttpURLConnection`.** Sous forte charge, il ouvrait sans arrêt de nouvelles connexions, ce qui a épuisé les ports locaux (`Address already in use`). L'erreur a même touché le test WebClient suivant (8 % d'erreurs à 200 utilisateurs).
- **Correction** dans [HttpClientsConfig.java](service-client/src/main/java/ma/etudecas3/client/config/HttpClientsConfig.java) et [application.yml](service-client/src/main/resources/application.yml) : les trois clients utilisent maintenant un pool de 500 connexions (Feign passe par `feign-hc5`). Après correction, les trois techniques donnent des résultats proches et 0 % d'erreur.

### Tableau 3 — Résilience (partie F)

Les scénarios sont automatisés dans `scripts/resilience.ps1`. L'outil envoie 100 req/s réparties sur rest, feign et webclient, arrête le composant à t = 15 s, le relance à t = 30 s, et écrit une chronologie seconde par seconde dans un CSV.

```powershell
.\scripts\resilience.ps1 -Mode eureka -Scenario voiture     # F1 panne service-voiture
.\scripts\resilience.ps1 -Mode eureka -Scenario discovery   # F2 panne Eureka / Consul
.\scripts\resilience.ps1 -Mode eureka -Scenario client      # F3 panne + ré-enregistrement du client
```

> ⚠️ **Ces scénarios n'ont pas encore été exécutés.** De même, la campagne de performance **Consul** reste à lancer (`.\scripts\stack.ps1 start consul` puis `./scripts/bench.sh consul`). Les colonnes ci-dessous donnent le **comportement attendu** d'après la configuration. Il faut les remplacer par les mesures.

| Scénario | Comportement attendu (à vérifier) |
|---|---|
| Panne service-voiture | Échec immédiat (503, *connection refused*) pour les 3 clients : aucun fallback. Reprise dès le redémarrage, ou jusqu'à environ 35 s plus tard à cause du cache du load balancer |
| Panne Eureka / Consul | Les appels continuent grâce au cache local (registre Eureka copié dans le client, cache du Spring Cloud LoadBalancer) |
| Panne service-client | Le client est indisponible. Après relance, il se ré-enregistre en quelques secondes (heartbeat 5 s pour Eureka, health check 5 s pour Consul) |

### Tableau 4 — Simplicité

| Critère | RestTemplate | Feign | WebClient |
|---|---|---|---|
| Configuration initiale | Bean `@LoadBalanced` + réglage du pool | `@EnableFeignClients` + propriétés YAML | Bean `WebClient.Builder` `@LoadBalanced` + `HttpClient` Netty |
| Lignes de code de l'appel | 1 (mais URL construite à la main) | 0 (interface de 2 lignes) | 5 (chaîne `get().uri().retrieve().bodyToMono().block()`) |
| Complexité | Faible, API « ancienne » (en maintenance) | **La plus faible**, la plus lisible | Moyenne : modèle réactif, intérêt réel en non-bloquant |

## Analyse (partie H)

- **Meilleure latence en charge.** À configuration égale, les trois clients sont très proches : moins de 3 ms d'écart jusqu'à 100 utilisateurs. La latence est dominée par les 30 ms du service voiture. À 500 utilisateurs, **Feign** a la meilleure moyenne (182 ms). **WebClient utilisé avec `block()`** est le moins bon (208 ms, P95 411 ms) : bloquer un client réactif ajoute un changement de thread (Tomcat vers Netty, puis retour) sans profiter du non-bloquant.
- **Débit maximal.** Feign ≈ 2 700 req/s, RestTemplate ≈ 2 550 req/s, WebClient ≈ 2 380 req/s, tous à 500 utilisateurs. Le plafond vient surtout des 200 threads Tomcat de service-client et service-voiture : 200 / 0,031 s ≈ 6 400 req/s en théorie, réduits par le partage du CPU avec le générateur de charge sur le même PC.
- **Maintenance.** Feign est le plus simple : une interface déclarative, aucune URL à construire. RestTemplate est simple mais en maintenance. WebClient n'est intéressant que dans une chaîne réactive complète.
- **Le piège principal ne vient pas de la technique choisie, mais de son pool de connexions par défaut.** Le mauvais réglage par défaut a divisé le débit de RestTemplate par 16, et Feign sans pool a provoqué des erreurs. Il faut toujours régler le pool et les timeouts.
- **Eureka vs Consul.** La découverte n'intervient pas à chaque requête : la liste des instances est en cache côté client. L'impact sur la latence devrait donc être négligeable. La comparaison chiffrée reste à faire avec `bench.sh consul`.

## Tests automatisés

```bash
mvn test
```

- `CarControllerTest` vérifie le JSON et le 404 de service-voiture.
- `ThreeClientsTest` vérifie que RestTemplate, Feign et WebClient renvoient le même objet, grâce à un faux service-voiture exposé dans le même contexte.
