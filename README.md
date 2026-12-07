# CloudTrader

CloudTrader is a small paper-trading backend used to explore Spring Boot services, MySQL, transaction safety, SQL aggregation, and local deployment. It does not connect to an exchange and does not use real market data.

## Scope and architecture

The project has two Java 21 / Spring Boot services and one MySQL database:

| Component | Responsibility |
|---|---|
| `market-service` (8081) | Generates prices for AAPL, GOOGL, MSFT, TSLA, and AMZN once per second; serves latest prices, recent history, and stored-history statistics. |
| `portfolio-service` (8082) | Validates paper trades, records the trade ledger, and calculates positions and P&L. It requests prices from `market-service` over HTTP. |
| MySQL 8 | Stores `price_history` and `trades`. Both services connect to the same database instance, while each service owns its own table. |

The shared database is a deliberate simplification for this learning project. It means the services are not independently deployable with separate databases, and `portfolio-service` depends on `market-service` being reachable when a trade is placed or a portfolio is valued.

### Trade lifecycle and concurrency

1. `portfolio-service` normalizes the symbol and validates the side and positive quantity.
2. It asks `market-service` for the current price **before** opening a database transaction. A missing price or downstream failure prevents the trade from being recorded.
3. `TradeExecutionService` opens a MySQL transaction and locks a row for the symbol in `trade_symbol_locks` with `SELECT ... FOR UPDATE`.
4. For a SELL, it sums recorded buys minus sells while holding that lock. It rejects the sell if the ledger does not contain enough shares, otherwise it inserts the trade before the transaction commits.

Trades for different symbols can proceed independently. A row per symbol also makes the first trade safe: the lock row is inserted if it does not exist. The lock is held only for the balance check and insert, not for the HTTP call. A MySQL-backed integration test races two sells against the same ten shares and checks that only one seven-share sale is committed.

### Data and accounting model

- `price_history` stores each generated price as `DECIMAL(12,2)`. Retention keeps the newest configured number of rows by actual row order, not by assuming IDs are gap-free.
- `trades` is an append-only paper-trade ledger. It records symbol, side, quantity, execution price, and time. Holdings are derived from the ledger rather than stored separately.
- Monetary values are represented as `BigDecimal` in Java and `DECIMAL` in MySQL. Values are rounded to two places with `HALF_UP` where a result is formed.
- Position quantity is buys minus sells. `netInvested` is total buy cost minus sell proceeds. The displayed P&L is current market value of remaining shares minus `netInvested`; this cash-flow measure includes gains or losses from sold shares. It is not broker-style tax-lot or weighted-average-cost accounting.

The API has no users or cash balances. Every caller sees the same portfolio, there are no fees or taxes, and short selling is rejected by the available-share check. Prices are a bounded random walk (at most 1% per one-second tick, rounded to cents, with a $1.00 floor), not a model of an exchange or actual volatility.

## Local development

Requirements: Java 21, Maven, Docker, and Python 3 for the benchmark scripts.

Create local-only database passwords in your shell; do not commit them:

```bash
export MYSQL_ROOT_PASSWORD="$(openssl rand -hex 16)"
export MYSQL_PASSWORD="$(openssl rand -hex 16)"

docker run -d --name cloudtrader-mysql -p 3307:3306 \
  -e MYSQL_ROOT_PASSWORD="$MYSQL_ROOT_PASSWORD" \
  -e MYSQL_DATABASE=cloudtrader \
  -e MYSQL_USER=trader \
  -e MYSQL_PASSWORD="$MYSQL_PASSWORD" \
  mysql:8.4

export DB_URL=jdbc:mysql://localhost:3307/cloudtrader
export DB_USER=trader
export DB_PASSWORD="$MYSQL_PASSWORD"
```

In separate terminals, build and start the services:

```bash
mvn -B package -f market-service/pom.xml
mvn -B package -f portfolio-service/pom.xml
java -jar market-service/target/market-service.jar
java -jar portfolio-service/target/portfolio-service.jar
```

Both services require `DB_PASSWORD`; the application configuration has no checked-in password default. The database tables are created from the service schema files on startup.

Example requests:

```bash
curl localhost:8081/prices
curl localhost:8081/prices/AAPL
curl "localhost:8081/prices/AAPL/history?limit=5"
curl localhost:8081/prices/stats

curl -X POST localhost:8082/trades -H "Content-Type: application/json" \
  -d '{"symbol":"AAPL","side":"BUY","quantity":10}'
curl -X POST localhost:8082/trades -H "Content-Type: application/json" \
  -d '{"symbol":"AAPL","side":"SELL","quantity":4}'
curl localhost:8082/trades
curl localhost:8082/portfolio
curl "localhost:8082/portfolio?method=java"
```

The `method=java` option is kept to compare Java-side aggregation with the default SQL `GROUP BY` calculation; both use the same ledger and accounting formula.

## Tests

Run both service suites:

```bash
mvn -B verify -f market-service/pom.xml
mvn -B verify -f portfolio-service/pom.xml
```

Unit tests cover price generation, decimal aggregation, partial and complete sales, invalid trade requests, and downstream HTTP errors and timeouts. MySQL integration tests verify retention across auto-increment ID gaps and the concurrent-sell guarantee. They run when `MYSQL_TEST_URL`, `MYSQL_TEST_USER`, and `MYSQL_TEST_PASSWORD` point at a disposable MySQL database; otherwise JUnit reports them as skipped. Jenkins starts a temporary MySQL container for these tests. You can run them locally against a separate test database by exporting the same variables first.

## Benchmarks

`benchmark/RESULTS.md` records the machine, seeded data sizes, warm-up and sample counts, and measured results. In the recorded local run, `/prices/stats` median latency was 405.78 ms with about one million rows and 20.87 ms with retention at about 50,000 rows. For 100,000 trades, SQL aggregation reduced measured calculation median by roughly 34% compared with the Java loop.

These are local measurements from one machine and a single MySQL Docker setup. They demonstrate the effect of bounded history and moving aggregation into SQL; they are not production capacity or general performance guarantees. The README retains the source measurements in [`benchmark/RESULTS.md`](benchmark/RESULTS.md); rerun them before making new performance claims.

To reproduce the experiments after starting both services with the local database above:

```bash
# Reset tables before seeding. Keep the password in the shell environment.
docker exec -i -e MYSQL_PWD="$MYSQL_PASSWORD" cloudtrader-mysql \
  mysql -utrader cloudtrader -e "TRUNCATE price_history; TRUNCATE trades;"

# Experiment A: compare the stats endpoint with retention disabled and enabled.
docker exec -i -e MYSQL_PWD="$MYSQL_PASSWORD" cloudtrader-mysql \
  mysql -utrader cloudtrader < benchmark/seed_prices.sql
RETENTION_ENABLED=false java -jar market-service/target/market-service.jar
python3 benchmark/benchmark.py http://localhost:8081/prices/stats
# Stop that process, restart without RETENTION_ENABLED=false, wait for about 50,000 rows,
# then run the same benchmark command again.

# Experiment B: compare Java-loop and SQL aggregation using the 100,000-row trade seed.
docker exec -i -e MYSQL_PWD="$MYSQL_PASSWORD" cloudtrader-mysql \
  mysql -utrader cloudtrader < benchmark/seed_trades.sql
python3 benchmark/benchmark.py "http://localhost:8082/portfolio?method=java"
python3 benchmark/benchmark.py "http://localhost:8082/portfolio?method=sql"
```

`benchmark.py` performs 20 warm-up requests followed by 200 sequential measured requests and reports median and p95 latency. These procedures use real seed scripts checked into `benchmark/`; the reported numbers should be remeasured if code, database, or machine changes.

## Docker Desktop Kubernetes

Build local images with an explicit tag. `local` is convenient for a manual run; Jenkins uses the Git commit SHA instead.

```bash
IMAGE_TAG=local
docker build -t "market-service:$IMAGE_TAG" market-service
docker build -t "portfolio-service:$IMAGE_TAG" portfolio-service
```

Create the Kubernetes Secret from shell variables, then apply the database and service resources. The Secret itself is intentionally not stored in this repository:

```bash
: "${MYSQL_ROOT_PASSWORD:?set a local root password first}"
: "${MYSQL_PASSWORD:?set a local app password first}"
python3 -c 'import base64,os; enc=lambda n: base64.b64encode(os.environ[n].encode()).decode(); print("apiVersion: v1\nkind: Secret\nmetadata:\n  name: mysql-secret\ntype: Opaque\ndata:\n  root-password: "+enc("MYSQL_ROOT_PASSWORD")+"\n  password: "+enc("MYSQL_PASSWORD"))' \
  | kubectl apply -f -

kubectl apply -f k8s/mysql.yaml
kubectl rollout status statefulset/mysql --timeout=180s
kubectl apply -f k8s/market-service.yaml -f k8s/portfolio-service.yaml
kubectl rollout restart deployment/market-service deployment/portfolio-service
kubectl rollout status deployment/market-service --timeout=180s
kubectl rollout status deployment/portfolio-service --timeout=180s
```

The checked-in manifests use `market-service:local` and `portfolio-service:local` with `IfNotPresent` for this local workflow. Rebuild the local tags before restarting the deployments. The portfolio service is exposed on NodePort 30082. To remove the stack, run `kubectl delete -f k8s/` and then delete the `mysql-data-mysql-0` PVC if you also want to remove its stored data.

This is a single-replica Docker Desktop setup with one local MySQL volume, not a highly available or production Kubernetes deployment.

## Jenkins pipeline

The `Jenkinsfile` expects a self-hosted Jenkins agent with Java 21, Maven, Docker, `kubectl`, `curl`, and Python 3 on `PATH`, plus access to Docker Desktop Kubernetes. Configure Jenkins Secret Text credentials with IDs `mysql-root-password` and `mysql-app-password` before running the pipeline. It starts a temporary MySQL container for integration tests, then creates/updates the Kubernetes Secret from those credentials; passwords are not embedded in the repository.

The pipeline checks out the commit, builds both jars, runs the unit and MySQL integration tests, builds images tagged with the short Git SHA, deploys those exact tags, waits for database and application rollouts, checks both health endpoints, then exercises a one-share BUY → portfolio read → SELL round trip. It uses `kubectl port-forward` to reach the cluster-only market service. The smoke test restores the original share quantity, though it leaves two audit rows in the local trade ledger.

The pipeline deploys to the Jenkins agent's local Kubernetes context; it is not a generic cloud deployment pipeline. Jenkins and Kubernetes were not exercised as part of the local Maven test run unless explicitly reported by CI.

## Known limitations and realistic next steps

- One shared MySQL instance couples both services at the database level.
- The portfolio is global and has no user identity, cash ledger, order lifecycle, fees, or market execution.
- The price source is synthetic and the generator's in-memory current price assumes one market-service replica.
- MySQL and Kubernetes each run as a single replica in the local setup; the 1 GiB PVC is a development default.
- The REST calls have bounded connect and response timeouts, but no retry, circuit breaker, or asynchronous queue. That is intentional for this small project.
- A production system would need real market-data licensing, authentication, per-user accounting, idempotent order handling, database isolation and migration strategy, monitoring, secret management, and a deployment platform designed for its availability targets.
