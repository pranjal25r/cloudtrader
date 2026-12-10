pipeline {
    agent any

    options {
        disableConcurrentBuilds()
    }

    environment {
        IMAGE_TAG = 'local'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.IMAGE_TAG = sh(script: 'git rev-parse --short=12 HEAD', returnStdout: true).trim()
                }
            }
        }

        stage('Build') {
            steps {
                sh 'mvn -B -DskipTests package -f market-service/pom.xml'
                sh 'mvn -B -DskipTests package -f portfolio-service/pom.xml'
            }
        }

        stage('Unit and Integration Tests') {
            steps {
                withCredentials([
                    string(credentialsId: 'mysql-root-password', variable: 'MYSQL_ROOT_PASSWORD'),
                    string(credentialsId: 'mysql-app-password', variable: 'MYSQL_PASSWORD')
                ]) {
                    sh '''
                        set +x
                        docker rm -f cloudtrader-test-db >/dev/null 2>&1 || true
                        docker run -d --name cloudtrader-test-db -p 127.0.0.1:3308:3306 \
                          -e MYSQL_ROOT_PASSWORD \
                          -e MYSQL_DATABASE=cloudtrader \
                          -e MYSQL_USER=trader \
                          -e MYSQL_PASSWORD mysql:8.4 >/dev/null
                        cleanup() { docker rm -f cloudtrader-test-db >/dev/null 2>&1 || true; }
                        trap cleanup EXIT
                        ready=0
                        export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"
                        for attempt in $(seq 1 60); do
                          if docker exec -e MYSQL_PWD cloudtrader-test-db mysqladmin ping -h 127.0.0.1 \
                               -uroot --silent >/dev/null 2>&1; then
                            ready=1
                            break
                          fi
                          sleep 1
                        done
                        test "$ready" -eq 1
                        unset MYSQL_PWD

                        export MYSQL_TEST_URL=jdbc:mysql://127.0.0.1:3308/cloudtrader
                        export MYSQL_TEST_USER=trader
                        export MYSQL_TEST_PASSWORD="$MYSQL_PASSWORD"
                        mvn -B verify -f market-service/pom.xml
                        mvn -B verify -f portfolio-service/pom.xml
                    '''
                }
            }
        }

        stage('Docker Build') {
            steps {
                sh 'docker build --label org.opencontainers.image.revision="$IMAGE_TAG" -t "market-service:$IMAGE_TAG" market-service'
                sh 'docker build --label org.opencontainers.image.revision="$IMAGE_TAG" -t "portfolio-service:$IMAGE_TAG" portfolio-service'
            }
        }

        stage('Deploy Database') {
            when {
                expression { env.BRANCH_NAME == null || env.BRANCH_NAME == 'main' }
            }
            steps {
                withCredentials([
                    string(credentialsId: 'mysql-root-password', variable: 'MYSQL_ROOT_PASSWORD'),
                    string(credentialsId: 'mysql-app-password', variable: 'MYSQL_PASSWORD')
                ]) {
                    sh '''
                        set +x
                        python3 -c 'import base64,os; enc=lambda n: base64.b64encode(os.environ[n].encode()).decode(); print("apiVersion: v1\nkind: Secret\nmetadata:\n  name: mysql-secret\ntype: Opaque\ndata:\n  root-password: "+enc("MYSQL_ROOT_PASSWORD")+"\n  password: "+enc("MYSQL_PASSWORD"))' \
                          | kubectl apply -f -
                        kubectl apply -f k8s/mysql.yaml
                        kubectl rollout status statefulset/mysql --timeout=180s
                    '''
                }
            }
        }

        stage('Deploy Services') {
            when {
                expression { env.BRANCH_NAME == null || env.BRANCH_NAME == 'main' }
            }
            steps {
                sh '''
                    sed "s|image: market-service:local|image: market-service:${IMAGE_TAG}|" \
                      k8s/market-service.yaml | kubectl apply -f -
                    sed "s|image: portfolio-service:local|image: portfolio-service:${IMAGE_TAG}|" \
                      k8s/portfolio-service.yaml | kubectl apply -f -
                    kubectl rollout status deployment/market-service --timeout=180s
                    kubectl rollout status deployment/portfolio-service --timeout=180s
                '''
            }
        }

        stage('Smoke Test') {
            when {
                expression { env.BRANCH_NAME == null || env.BRANCH_NAME == 'main' }
            }
            steps {
                sh '''
                    set -eu
                    kubectl port-forward service/market-service 18081:8081 >/dev/null 2>&1 &
                    market_forward_pid=$!
                    cleanup_forward() { kill "$market_forward_pid" >/dev/null 2>&1 || true; }
                    trap cleanup_forward EXIT
                    ready=0
                    for attempt in $(seq 1 30); do
                      if curl -fsS http://localhost:18081/actuator/health >/dev/null; then
                        ready=1
                        break
                      fi
                      sleep 1
                    done
                    test "$ready" -eq 1
                    curl -fsS http://localhost:30082/actuator/health >/dev/null

                    quantity() {
                      printf '%s' "$1" | python3 -c 'import json,sys; p=json.load(sys.stdin); print(next((h["quantity"] for h in p["holdings"] if h["symbol"] == "AAPL"), 0))'
                    }

                    baseline=$(quantity "$(curl -fsS http://localhost:30082/portfolio)")
                    bought=0
                    cleanup() {
                      if [ "$bought" -eq 1 ]; then
                        curl -fsS -X POST http://localhost:30082/trades \
                          -H 'Content-Type: application/json' \
                          -d '{"symbol":"AAPL","side":"SELL","quantity":1}' >/dev/null || true
                      fi
                    }
                    trap cleanup EXIT

                    curl -fsS -X POST http://localhost:30082/trades \
                      -H 'Content-Type: application/json' \
                      -d '{"symbol":"AAPL","side":"BUY","quantity":1}' >/dev/null
                    bought=1
                    after_buy=$(quantity "$(curl -fsS http://localhost:30082/portfolio)")
                    test "$after_buy" -eq "$((baseline + 1))"

                    curl -fsS -X POST http://localhost:30082/trades \
                      -H 'Content-Type: application/json' \
                      -d '{"symbol":"AAPL","side":"SELL","quantity":1}' >/dev/null
                    bought=0
                    after_round_trip=$(quantity "$(curl -fsS http://localhost:30082/portfolio)")
                    test "$after_round_trip" -eq "$baseline"
                '''
            }
        }
    }
}
