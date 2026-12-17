# WaterSim 배포 가이드 (GitHub 업로드 + AWS 배포)

이 문서는 두 가지를 다룹니다.

1. **GitHub에 올리기 전에 할 일** (비밀번호가 새어 나가지 않게 정리)
2. **AWS에 올리는 방법** (EC2 + RDS(MySQL) 구성, 가장 단순한 형태)

> ⚠️ 이 문서의 명령어와 설정은 제가 실제 AWS 계정에서 실행해 본 것이 아니라, 프로젝트 구조(Spring Boot 4.0.8, JDK 21, Gradle, 포트 8081, MySQL)에 맞춰 정리한 것입니다.
> 화면 이름, 패키지 이름, 요금은 바뀔 수 있으니 막히면 AWS 공식 문서를 함께 확인하세요.

---

## 0. 먼저 알아둘 점

| 항목 | 내용 |
|---|---|
| 서버 대수 | **반드시 1대만** 띄웁니다. 실행 중인 시뮬레이션이 서버 메모리에 있어서, 2대 이상(오토스케일링, 로드밸런서 뒤 여러 대)이면 화면마다 다른 상태가 보입니다. |
| 서버 재시작 | 실행 중이던 시뮬레이션은 재시작하면 사라지고, 다음 시작 때 `RUNNING` 이력은 `ABORTED`로 정리됩니다. (정상 동작입니다.) |
| 샘플 계정 | `sql/watersim_schema.sql` 아래쪽에 `admin / 1234` 같은 **샘플 계정**이 들어 있습니다. **운영 DB에는 넣지 마세요.** (6번 참고) |
| 시간대 | DB 접속 주소에 `serverTimezone=Asia/Seoul`이 있어서 서버 시간대와 상관없이 한국 시간으로 저장됩니다. |
| HTTPS | 로그인이 있는 서비스라서 외부에 공개하려면 HTTPS가 필요합니다. 도메인이 있어야 가장 쉽습니다. |

### 배포 구조

```
인터넷 ──(80/443)──> [EC2: Nginx] ──(127.0.0.1:8081)──> [Spring Boot jar]
                                                              │
                                                  (3306, 같은 VPC 안에서만)
                                                              ▼
                                                      [RDS: MySQL]
```

- 사용자는 Nginx(80/443)에만 접속합니다. 8081 포트는 바깥에 열지 않습니다.
- RDS는 인터넷에 공개하지 않고, EC2에서만 접속할 수 있게 합니다.

---

## 1. GitHub에 올리기 전에

### 1-1. 저장소 범위

저장소에는 **IntelliJ 프로젝트 폴더 전체**(`build.gradle`이 있는 폴더)를 올립니다.
`stepX` 폴더들은 작업용 전달 폴더라서 올리지 않습니다.

```
watersim/
├─ build.gradle
├─ settings.gradle
├─ gradlew, gradlew.bat, gradle/wrapper/   ← 꼭 포함 (없으면 다른 PC에서 빌드가 안 됩니다)
├─ sql/                                    ← watersim_schema.sql
├─ src/
├─ README.md
├─ DEPLOY.md
└─ .gitignore
```

### 1-2. `.gitignore` 만들기

프로젝트 맨 위 폴더에 `.gitignore` 파일을 만들고 아래를 넣습니다. (IntelliJ가 이미 만들어 두었다면 아래 항목이 있는지만 확인하세요.)

```gitignore
# 빌드 결과
build/
.gradle/
out/

# IntelliJ
.idea/
*.iml

# 비밀번호가 들어 있는 설정 (실제 값은 절대 올리지 않기)
application-local.properties
application-prod.properties
*.env
.env

# 로그
*.log
```

### 1-3. 비밀번호 확인 (가장 중요)

`src/main/resources/application.properties`의 DB 비밀번호가 **실제 비밀번호가 아닌지** 확인합니다.

- 현재 저장소용 파일은 `사용자이름` / `비밀번호` 자리표시자입니다. **자리표시자 상태로 올리는 것이 안전합니다.**
- 내 PC에서 쓰는 실제 값은 `application-local.properties`에 따로 두고(위 `.gitignore`로 제외됨), 실행할 때 `--spring.profiles.active=local`로 켜거나, IntelliJ 실행 설정의 Active profiles에 `local`을 적습니다.
- 운영(AWS)에서는 파일이 아니라 **환경변수**로 넣습니다. (4-5 참고)

> 🚨 실제 비밀번호를 한 번이라도 커밋해서 올렸다면, 파일에서 지워도 **커밋 기록에 남아 있습니다.**
> 이 경우 해당 DB 비밀번호를 **반드시 새로 바꾸세요.** (저장소를 지우고 다시 만드는 것도 방법입니다.)

### 1-4. 올리기

```bash
cd 프로젝트폴더
git init
git add .
git status          # ← build/, .idea/, 비밀번호 파일이 목록에 없는지 눈으로 확인
git commit -m "WaterSim 초기 커밋"
git branch -M main
git remote add origin https://github.com/내아이디/watersim.git
git push -u origin main
```

`git status`에서 의심스러운 파일이 보이면 `.gitignore`를 고친 뒤 `git rm -r --cached 파일` 로 제외하고 다시 커밋합니다.

### 1-5. 저장소 공개 전 최종 확인

- [ ] `application.properties`에 실제 비밀번호가 없다
- [ ] `README.md` 맨 위 스크린샷 자리에 이미지를 넣었다
- [ ] README의 샘플 계정(`admin / 1234`)은 "개발용 샘플"이라고 적혀 있다
- [ ] 저장소 설명(Description)과 Topics(`spring-boot`, `mybatis`, `pid-control` 등)를 적었다

---

## 2. 운영용 jar 만들고 내 PC에서 먼저 확인

서버에서 빌드하지 말고, **내 PC에서 jar를 만들어 서버로 올리는 방식**이 메모리가 작은 서버에서 안전합니다.

```bash
./gradlew clean bootJar        # Windows: gradlew.bat clean bootJar
```

결과: `build/libs/watersim-0.0.1-SNAPSHOT.jar`

테스트까지 같이 돌리려면 `./gradlew clean build`를 쓰세요.

내 PC에서 jar로 실행해 보기:

```bash
java -jar build/libs/watersim-0.0.1-SNAPSHOT.jar --spring.profiles.active=local
```

`http://localhost:8081` 이 열리면 jar는 정상입니다. 이게 되어야 AWS에서도 됩니다.

---

## 3. AWS 준비물 만들기

### 3-1. RDS (MySQL)

1. RDS → **데이터베이스 생성** → MySQL 선택, 템플릿은 개발/테스트(또는 프리티어 가능 옵션)
2. 마스터 사용자 이름/비밀번호를 정하고 **따로 메모** (비밀번호 관리자 등에 보관)
3. **퍼블릭 액세스: 아니요**
4. 인스턴스 크기는 가장 작은 것으로 시작해도 됩니다. (요금은 공식 요금표 확인)
5. 생성이 끝나면 **엔드포인트 주소**(`xxxx.ap-northeast-2.rds.amazonaws.com`)를 메모

### 3-2. EC2

1. EC2 → **인스턴스 시작** → Amazon Linux 2023, 작은 인스턴스(예: t3.micro 급)
2. 키 페어를 새로 만들고 `.pem` 파일을 잘 보관 (재발급 불가)
3. 같은 VPC에 두고, 보안 그룹을 아래처럼 설정합니다.

### 3-3. 보안 그룹 (가장 많이 틀리는 부분)

| 대상 | 방향 | 포트 | 허용 대상 | 이유 |
|---|---|---|---|---|
| EC2 | 인바운드 | 22 (SSH) | **내 IP만** | 관리용 접속 (`0.0.0.0/0` 금지) |
| EC2 | 인바운드 | 80, 443 | 모든 곳 | 사용자 접속 |
| EC2 | 인바운드 | 8081 | **열지 않음** | Nginx가 내부에서만 전달 |
| RDS | 인바운드 | 3306 | **EC2의 보안 그룹** | EC2에서만 DB 접속 가능 |

> RDS 인바운드 소스에는 IP 대신 **EC2의 보안 그룹**을 선택하면, EC2 IP가 바뀌어도 계속 연결됩니다.

### 3-4. (선택) 고정 IP / 도메인

- EC2는 재시작하면 공인 IP가 바뀝니다. 계속 쓰려면 **Elastic IP**를 연결하세요. (공인 IPv4 주소에는 요금이 붙을 수 있으니 요금표 확인)
- HTTPS를 하려면 도메인이 필요합니다. 도메인의 A 레코드를 EC2의 IP로 연결합니다.

---

## 4. EC2에 설치하고 실행하기

### 4-1. 접속

```bash
ssh -i 내키.pem ec2-user@EC2공인IP
```

### 4-2. 필요한 프로그램 설치

```bash
sudo dnf update -y
sudo dnf install -y java-21-amazon-corretto-headless nginx mariadb105
java -version        # 21 로 나오는지 확인
```

(`mariadb105`는 DB 접속 확인용 클라이언트입니다. 패키지 이름이 다르면 `dnf search mariadb`로 찾으세요.)

### 4-3. DB 만들기 (RDS에 SQL 실행)

내 PC의 `sql/` 폴더를 EC2로 복사합니다.

```bash
# 내 PC에서
scp -i 내키.pem -r sql ec2-user@EC2공인IP:~/
```

EC2에서 RDS에 접속해 SQL을 **아래 순서대로** 실행합니다.

```bash
mysql -h RDS엔드포인트 -u 마스터사용자 -p
```

```sql
SOURCE sql/watersim_schema.sql;   -- ⚠️ 아래 6번 먼저 읽기. 파일 아래쪽 "샘플 데이터" 부분은 운영 DB에서 빼고 실행
```

`watersim_schema.sql` 하나에 DB 생성, 테이블 6개, 샘플 데이터가 모두 들어 있습니다. 한 번만 실행하세요.

운영용 DB 계정을 따로 만들어 쓰는 것을 권장합니다. (마스터 계정을 앱에서 쓰지 않기)

```sql
CREATE USER 'watersim_app'@'%' IDENTIFIED BY '강한비밀번호';
GRANT SELECT, INSERT, UPDATE, DELETE ON watersim.* TO 'watersim_app'@'%';
FLUSH PRIVILEGES;
```

### 4-4. jar 올리기

```bash
# 내 PC에서
scp -i 내키.pem build/libs/watersim-0.0.1-SNAPSHOT.jar ec2-user@EC2공인IP:~/
```

```bash
# EC2에서
sudo mkdir -p /opt/watersim /etc/watersim
sudo mv ~/watersim-0.0.1-SNAPSHOT.jar /opt/watersim/watersim.jar
```

### 4-5. 환경변수 파일 (비밀번호는 여기에만)

```bash
sudo nano /etc/watersim/watersim.env
```

```properties
SPRING_DATASOURCE_URL=jdbc:mysql://RDS엔드포인트:3306/watersim?serverTimezone=Asia/Seoul&characterEncoding=UTF-8
SPRING_DATASOURCE_USERNAME=watersim_app
SPRING_DATASOURCE_PASSWORD=강한비밀번호

# 8081은 Nginx만 접근하도록 내부 주소로만 열기
SERVER_ADDRESS=127.0.0.1

# Nginx 뒤에서 https 주소가 올바르게 만들어지도록
SERVER_FORWARD_HEADERS_STRATEGY=framework

# 메모리가 작은 서버용 (예: 1GB 인스턴스)
JAVA_OPTS=-Xmx512m
```

```bash
sudo chmod 600 /etc/watersim/watersim.env      # 나만 읽을 수 있게
sudo chown root:root /etc/watersim/watersim.env
```

> 이 값들은 `application.properties`의 같은 설정보다 **우선** 적용됩니다. (코드 수정 불필요)
> HTTPS가 정상 동작한 뒤에는 `SERVER_SERVLET_SESSION_COOKIE_SECURE=true` 도 추가하세요. (HTTPS 전에 켜면 로그인이 유지되지 않습니다.)

### 4-6. 서비스로 등록 (서버를 껐다 켜도 자동 실행)

```bash
sudo useradd -r -s /sbin/nologin watersim
sudo chown -R watersim:watersim /opt/watersim
sudo nano /etc/systemd/system/watersim.service
```

```ini
[Unit]
Description=WaterSim
After=network.target

[Service]
User=watersim
EnvironmentFile=/etc/watersim/watersim.env
ExecStart=/bin/sh -c 'exec /usr/bin/java $JAVA_OPTS -jar /opt/watersim/watersim.jar'
Restart=on-failure
RestartSec=5

[Install]
WantedBy=multi-user.target
```

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now watersim
sudo systemctl status watersim          # active (running) 인지
sudo journalctl -u watersim -f          # 로그 보기 (Ctrl+C 로 종료)
```

로그에 `Started WatersimApplication`이 보이면 성공입니다.
EC2 안에서 `curl -I http://127.0.0.1:8081/login` 이 응답하는지도 확인하세요.

### 4-7. Nginx 연결

```bash
sudo nano /etc/nginx/conf.d/watersim.conf
```

```nginx
server {
    listen 80;
    server_name 내도메인.com;        # 도메인이 없으면 _ 

    location / {
        proxy_pass http://127.0.0.1:8081;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

```bash
sudo nginx -t                      # syntax is ok 가 나와야 함
sudo systemctl enable --now nginx
```

브라우저에서 `http://EC2공인IP` 또는 `http://내도메인.com` 으로 로그인 화면이 열리면 연결 성공입니다.

### 4-8. HTTPS (도메인이 있을 때)

Let's Encrypt(certbot)로 무료 인증서를 받아 Nginx에 적용하는 방법이 가장 흔합니다.
Amazon Linux 2023에서 certbot 설치 방법은 배포판 상황에 따라 다를 수 있으니 **certbot 공식 안내(Nginx + Linux 선택)** 를 따르세요.

- 도메인 없이 IP로만 접속하면 정식 HTTPS 인증서를 받을 수 없습니다. 이 경우 포트폴리오 시연 정도로만 쓰고 개인정보는 넣지 마세요.
- 대안: 로드밸런서(ALB) + AWS Certificate Manager(ACM). 다만 ALB는 별도 요금이 듭니다.

HTTPS가 적용되면 4-5의 `SERVER_SERVLET_SESSION_COOKIE_SECURE=true` 를 추가하고 `sudo systemctl restart watersim` 합니다.

---

## 5. 배포 후 확인 체크리스트

- [ ] 로그인 화면이 열린다
- [ ] 회원가입 → 로그인 → 물탱크 만들기가 된다
- [ ] 시뮬레이션 시작 → 그래프가 1초마다 움직인다
- [ ] 정지 → 시뮬레이션 이력에 저장된다 (DB 쓰기 확인)
- [ ] 관리자로 로그인하면 `/admin/members`, `/admin/simulations`가 열린다
- [ ] 일반 회원으로 `/admin/members`에 접근하면 막힌다
- [ ] 서버 재시작(`sudo systemctl restart watersim`) 후에도 정상 실행된다
- [ ] 바깥에서 `EC2IP:8081`, `RDS엔드포인트:3306`에 직접 접속이 **안 된다** (정상)

---

## 6. 운영 계정 정리 (샘플 계정 `admin / 1234` 쓰지 않기)

비밀번호 `1234`인 관리자 계정을 인터넷에 공개하면 누구나 관리자로 들어올 수 있습니다.

권장 순서:

1. 운영 DB에는 `watersim_schema.sql`에서 **`===== 샘플 데이터 (개발용) =====` 아래를 모두 빼고** 실행합니다. (`CREATE DATABASE`와 `CREATE TABLE` 부분만)
2. 이미 샘플이 들어갔다면 삭제합니다.
   ```sql
   DELETE FROM water_outlet;   -- 샘플 물탱크의 수도
   DELETE FROM water_tank;     -- 샘플 물탱크 (user01 소유)
   DELETE FROM member WHERE user_id IN ('admin', 'user01', 'user02', 'user03');
   ```
   (샘플 외에 이 계정으로 만든 물탱크/이력이 있으면 외래키 때문에 삭제가 막힐 수 있습니다. 운영 DB에 이미 다른 데이터가 있다면 위 `DELETE FROM water_outlet;`, `DELETE FROM water_tank;`는 실행하지 말고 `WHERE`로 샘플만 지우세요. 그땐 `UPDATE member SET enabled = FALSE ...` 로 비활성화하세요.)
3. 화면에서 **회원가입**으로 내 계정을 만듭니다. (강한 비밀번호)
4. 그 계정을 관리자로 올립니다.
   ```sql
   UPDATE member SET role = 'ADMIN' WHERE user_id = '내아이디';
   ```
5. 다시 로그인해서 `/admin/members`가 열리는지 확인합니다.

---

## 7. 코드를 고친 뒤 다시 배포하기

```bash
# 내 PC
./gradlew clean bootJar
scp -i 내키.pem build/libs/watersim-0.0.1-SNAPSHOT.jar ec2-user@EC2공인IP:~/

# EC2
sudo systemctl stop watersim
sudo mv ~/watersim-0.0.1-SNAPSHOT.jar /opt/watersim/watersim.jar
sudo chown watersim:watersim /opt/watersim/watersim.jar
sudo systemctl start watersim
sudo journalctl -u watersim -n 50
```

- 재시작하면 **실행 중이던 시뮬레이션은 중단**됩니다. (이력은 `ABORTED`로 정리됨)
- DB 구조가 바뀌는 변경(SQL)이 있으면 jar를 올리기 **전에** SQL을 먼저 실행합니다.

---

## 8. 자주 막히는 곳

| 증상 | 확인할 것 |
|---|---|
| `systemctl status`가 failed | `journalctl -u watersim -n 100` 로그의 맨 아래 에러 확인 |
| `Communications link failure` / DB 연결 실패 | ① RDS 보안 그룹이 EC2 보안 그룹을 허용하는지 ② 엔드포인트/계정/비밀번호 ③ RDS와 EC2가 같은 VPC인지 |
| `Access denied for user` | 환경변수 파일의 계정/비밀번호, 계정에 DB 권한을 줬는지 |
| `Unknown database 'watersim'` | 4-3의 SQL을 실행했는지 |
| 브라우저에서 접속이 안 됨 | EC2 보안 그룹의 80/443 허용, `sudo systemctl status nginx` |
| 502 Bad Gateway | Spring Boot가 꺼져 있음 → `systemctl status watersim` |
| 로그인 후 바로 로그인 화면으로 돌아옴 | HTTPS 전에 `COOKIE_SECURE=true`를 켰는지, 또는 `X-Forwarded-Proto` 헤더 설정 확인 |
| 한글이 `???`로 보임 | DB 생성이 `utf8mb4`인지(`watersim_schema.sql`의 `CREATE DATABASE`에 있음), 접속 주소의 `characterEncoding=UTF-8` |
| 메모리 부족으로 서버가 죽음 | `JAVA_OPTS=-Xmx512m` 확인, 더 큰 인스턴스 사용 |

---

## 9. 비용과 정리

- EC2, RDS, 공인 IP, (ALB를 쓴다면) 로드밸런서에 모두 요금이 붙을 수 있습니다. 프리티어 조건은 바뀌므로 **AWS 결제 대시보드에서 예산 알림(Budgets)** 을 먼저 설정하세요.
- 시연이 끝나면 **인스턴스를 중지/삭제**하고, RDS는 스냅샷을 남긴 뒤 삭제하세요. (중지해도 저장소 요금은 계속될 수 있음)
- 포트폴리오에는 서버를 24시간 켜두기보다 **스크린샷 + 시연 영상(GIF)** 을 README에 넣어 두고, 면접 일정이 잡혔을 때만 서버를 켜는 방법도 있습니다.

---

## 10. 이 구성의 한계 (면접에서 물어볼 수 있는 부분)

- 서버 1대 구조입니다. 여러 대로 늘리려면 시뮬레이션 상태를 Redis 같은 외부 저장소로 옮기는 설계 변경이 필요합니다.
- 서버를 재시작하면 실행 중인 시뮬레이션이 중단됩니다.
- 관리자가 회원을 비활성화해도 이미 로그인된 세션은 만료될 때까지 유지됩니다. (새 시작은 막힘)
- 자동 배포(CI/CD), 컨테이너(Docker), 모니터링은 포함하지 않았습니다. 다음 단계로 GitHub Actions + Docker를 붙이는 것이 자연스러운 확장입니다.
