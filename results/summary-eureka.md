### Eureka — latence moyenne / P95 (ms) et débit (req/s)

| Méthode | 10 utilisateurs | 50 utilisateurs | 100 utilisateurs | 200 utilisateurs | 500 utilisateurs |
|---|---|---|---|---|---|
| RestTemplate | 34.1 / 48.8 ms · **293** req/s | 38.9 / 55.9 ms · **1283** req/s | 55.5 / 100.3 ms · **1794** req/s | 80.8 / 184.1 ms · **2454** req/s | 193.0 / 320.3 ms · **2555** req/s |
| Feign | 32.3 / 37.5 ms · **310** req/s | 35.7 / 52.5 ms · **1396** req/s | 52.1 / 82.7 ms · **1911** req/s | 83.5 / 206.5 ms · **2376** req/s | 182.0 / 317.6 ms · **2703** req/s |
| WebClient | 31.6 / 35.1 ms · **316** req/s | 38.2 / 58.4 ms · **1303** req/s | 56.9 / 115.1 ms · **1749** req/s | 83.2 / 146.9 ms · **2384** req/s | 207.6 / 410.9 ms · **2359** req/s |

### Eureka — CPU / mémoire (moyenne CPU % de la machine, max mémoire JVM)

| Méthode | Charge | CPU client | RAM client | CPU voiture | RAM voiture |
|---|---|---|---|---|---|
| RestTemplate | 100 | 22.2 % | 297 MB | 15.0 % | 259 MB |
| RestTemplate | 200 | 29.6 % | 299 MB | 19.7 % | 270 MB |
| RestTemplate | 500 | 30.5 % | 283 MB | 20.2 % | 295 MB |
| Feign | 100 | 26.4 % | 292 MB | 15.3 % | 252 MB |
| Feign | 200 | 31.5 % | 321 MB | 19.0 % | 261 MB |
| Feign | 500 | 32.0 % | 227 MB | 20.4 % | 267 MB |
| WebClient | 100 | 27.5 % | 282 MB | 13.7 % | 268 MB |
| WebClient | 200 | 30.3 % | 294 MB | 17.7 % | 281 MB |
| WebClient | 500 | 33.1 % | 305 MB | 17.5 % | 296 MB |

