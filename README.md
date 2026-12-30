# InvestReport | 월간 투자보고서 자동 생성 및 관리

InvestReport는 ETF 시세와 고객별 보유 수량을 바탕으로 월간 투자성과를 계산하고 보고서 초안을 만듭니다. 운용 담당자가 설명을 작성하고 승인 담당자가 검토해 공개하면, 고객은 본인의 승인된 보고서를 조회할 수 있습니다.

**[프로젝트 소개서](https://invest-report-mtxza6mm3a-du.a.run.app/presentation.html) · [서비스 데모](https://invest-report-mtxza6mm3a-du.a.run.app/?roles) · [고객용 앱 로그인](https://invest-report-mtxza6mm3a-du.a.run.app/app/index.html) · [API 명세서](https://invest-report-mtxza6mm3a-du.a.run.app/swagger-ui.html) · [개발 과정 및 설계 기록](DEVELOPMENT.md)**

> 미국 상장 ETF 15종의 실제 시세와 투자성향이 다른 가상 고객 5명의 모의 계좌를 사용합니다. 실제 증권 계좌에 연결하거나 주문을 실행하지 않습니다.

소개서 상단의 **발표 모드**를 켜면 클릭이나 Enter로 내용을 한 단계씩 볼 수 있습니다. 3쪽에서 고객을 고르면 4쪽에 같은 고객의 성과가 표시됩니다. 6쪽에서는 레버를 움직여 초안 작성부터 승인까지 살펴볼 수 있습니다. [오프라인용 HTML](docs/InvestReport.html)

**자동 검증**　보고서 작성부터 고객 조회까지 [자동화 테스트 22개와 별도의 Java 계산 검증](#ci-checks)을 실행합니다. 예를 들어 시세가 한 건이라도 빠지면 기존 가격을 보존하고 보고서 생성과 승인을 중단하는지 확인합니다.

이 저장소에는 시연 버전의 소스 코드와 [개발 기록](DEVELOPMENT.md)을 담았습니다. [공개 CI 실행 결과](https://github.com/bombsook/invest-report-portfolio/actions/workflows/ci.yml)에서 테스트와 빌드 상태를 확인할 수 있습니다. 실제 배포는 별도의 비공개 저장소에서 관리합니다.

## 3분 데모 가이드

[역할 선택 화면](https://invest-report-mtxza6mm3a-du.a.run.app/?roles)에서 **운용 담당자**로 시작하세요. 같은 탭에서 역할을 바꾸면서 고객 B의 보고서가 언제 공개되는지 확인할 수 있습니다. 처음에는 고객 A만 승인 완료 상태이고, 고객 B는 검토 대기 상태입니다.

| 역할 | 화면에서 할 일 | 확인할 내용 |
|---|---|---|
| 운용 담당자 | 기준월을 **2026년 11월**로 선택합니다. **고객별 보고서로 이동**을 누르고 고객 B의 **AI 작성 · 검수 · 고객 맞춤 설명**을 펼칩니다. **AI 초안 작성**, **AI 초안 작성 반영**, **설명 저장**을 차례로 누릅니다. | 설명을 저장해도 보고서는 검토 대기 상태입니다. 운용 담당자에게는 승인 버튼이 없습니다. |
| 승인 담당자 | 고객 B의 **승인 담당자로 전환**을 누릅니다. 저장된 설명을 검토한 뒤 **승인 및 공개**를 누릅니다. | 승인 담당자는 설명을 수정할 수 없습니다. 수정이 필요하면 운용 담당자로 돌아가 다시 저장합니다. |
| 고객 B | 승인된 보고서에서 **고객 B 화면에서 확인**을 누르고 2026년 11월 보고서를 엽니다. | 직원 화면과 고객 앱의 평가액, 월간 수익률, 담당자 설명을 비교합니다. |
| 관리자 | 고객 앱에서 **역할 변경**을 누르고 **관리자**를 선택합니다. **감사 기록**을 펼칩니다. | 같은 보고서에 대해 운용 담당자의 설명 저장과 승인 담당자의 승인이 따로 기록됩니다. |

다시 시작하려면 역할 선택 화면에서 **체험 데이터 초기화**를 누르세요. 이 탭에 저장한 모든 월의 모의 보고서와 종목 변경 내역도 함께 초기화됩니다.

### 공개 데모와 직원 로그인의 차이

| 구분 | 공개 데모 | 직원 접속 코드로 로그인 |
|---|---|---|
| 역할 전환 | 같은 탭에서 역할을 선택해 작성과 승인을 차례로 시연 | 역할별 코드로 로그인하고 서버에서 요청 권한을 검사 |
| 작업 기록 | 현재 탭의 브라우저 저장소에만 보관 | Cloud SQL에 저장 |
| 관리자 화면 | 선택한 월의 모의 계좌 현황과 이 탭의 작업 이력 | 서버와 DB 상태, 수집 결과, 감사 기록 |
| AI 작성 | 예시 문구를 사용하며 외부 AI 호출 없음 | 실제 API 연동 시 사용료 발생 가능 |

두 방식 모두 실제 시장 데이터를 조회합니다. 공개 데모에서 종목을 변경하거나 보고서를 승인해도 서버에 저장된 업무 데이터에는 영향을 주지 않습니다.

## 보고서가 고객에게 전달되기까지

| 업무 | 설계 이유와 구현 방식 |
|---|---|
| 시세 수집 | 종목마다 시세가 도착하는 시점이 다릅니다. Python으로 종가를 수집하고, Kotlin에서 필요한 종목과 날짜가 모두 있는지 검증합니다. |
| 투자성과 산출 | 직원과 고객이 같은 수치를 보도록 Java의 `BigDecimal`로 평가액과 수익률을 계산합니다. AI는 계산 결과를 바탕으로 설명 작성을 돕습니다. |
| 검토와 승인 | 시세 수집이 실패하면 기존 데이터를 보존하고 해당 월의 신규 보고서 생성과 승인을 차단합니다. Spring Security와 Kotlin으로 역할별 권한 및 승인 조건을 검사합니다. |
| 고객 제공 | 직원은 JavaScript 웹 화면에서 여러 고객의 진행 상황을 비교합니다. 고객은 Flutter 웹 앱에서 본인의 월별 성과와 종목별 비중을 확인합니다. |
| 운영 관리 | 관리자는 수집 결과와 오류, 응답 시간, 감사 기록을 확인합니다. 서버는 Cloud Run에서 실행하고 PostgreSQL 데이터는 Cloud SQL에 저장합니다. |

## 상세 설계와 검증

<details>
<summary><strong>01 · 투자성향에 따른 포트폴리오 구성</strong></summary>

[초기 설정](backend/src/main/resources/data.sql)의 자산군별 목표 비중입니다. 관리자는 ETF 종목 마스터에서 종목을 추가하거나 수집 대상에서 제외할 수 있습니다.

| 고객 | 투자성향 | 주식 | 채권 | 원자재 | 부동산 | 현금성 |
|---|---|---:|---:|---:|---:|---:|
| A | 안정형 | 10% | 55% | 5% | 5% | 25% |
| B | 안정추구형 | 25% | 45% | 10% | 10% | 10% |
| C | 위험중립형 | 45% | 30% | 10% | 10% | 5% |
| D | 적극투자형 | 65% | 15% | 10% | 5% | 5% |
| E | 공격투자형 | 85% | 5% | 5% | 5% | 0% |

[모의 계좌 생성기](data-collector/mock_broker.py)는 매월 10만 달러를 기준으로 자산군별 예산을 정하고, 같은 자산군의 ETF에 균등하게 배분합니다. 전월 말 종가로 살 수 있는 정수 수량만 반영하므로 실제 비중은 목표와 다를 수 있습니다. 남은 현금은 평가액에서 제외합니다. 월별로 수량을 다시 계산하므로 여러 달에 걸친 실계좌 거래 이력을 재현하지 않습니다.

</details>

<details>
<summary><strong>02 · 월간 수익률과 5년 통계의 차이</strong></summary>

**월간 보고서**는 전월 마지막 거래일과 선택한 월의 마지막 거래일 종가를 사용합니다. 진행 중인 달에는 수집 가능한 최근 종가를 사용합니다. 두 시점의 보유 수량은 동일하다고 가정합니다.

- 평가액 = 각 종목의 보유 수량에 종가를 곱한 뒤 모두 더한 금액
- 월간 가격수익률 = (기말 평가액 ÷ 기초 평가액 − 1) × 100
- SPY 대비 초과수익률(%p) = 포트폴리오 수익률(%) − SPY 수익률(%)

달러 기준이며 배당, 입출금, 매매, 환율, 세금 및 거래 비용은 반영하지 않습니다. SPY는 미국 주식시장과 비교하기 위한 공통 기준으로, 고객별 자산 배분과는 차이가 있습니다.

**[5년 통계 분석](data-collector/analytics.py)**은 Yahoo Finance의 수정주가를 사용합니다. 분배금 등의 조정 효과가 반영되므로 보고서의 가격수익률과 차이가 날 수 있습니다.

| 지표 | 계산 방법 |
|---|---|
| 일변동성 | 공통 일수익률의 표본 표준편차입니다. 연환산할 때는 √252를 곱합니다. |
| 상관관계 | 두 ETF의 일수익률이 함께 움직이는 정도를 피어슨 상관계수로 표시합니다. |
| 상승 지속성 | 직전 1·3·6·12개월 수익률이 양수였던 사례 중 다음 한 달도 상승한 비율입니다. 표본 수는 종목과 기간에 따라 다릅니다. |

변동성과 상관관계는 모든 종목에 동일한 기준일과 관측 구간을 적용합니다. 한 종목의 가격이 빠지면 그 가격이 필요한 두 구간의 수익률을 전 종목에서 제외합니다. 과거 상승 빈도만으로 향후 수익을 예측할 수는 없습니다.

</details>

<details>
<summary><strong>03 · 직원 권한과 승인 절차</strong></summary>

| 업무 | 관리자 | 운용 담당자 | 승인 담당자 |
|---|:---:|:---:|:---:|
| 종목 조회 및 통계 분석 | 가능 | 가능 | 가능 |
| 종목 관리, 운영 현황 및 감사 기록 조회 | 가능 | — | — |
| 시세 수집, 초안 생성 및 설명 편집 | 가능 | 가능 | — |
| 저장된 초안 승인 및 공개 | — | — | 가능 |

승인 시 서버는 초안의 보유 내역과 가격 기준일을 다시 확인합니다. 승인 담당자는 설명을 바꾸면서 승인할 수 없습니다. 수정이 필요하면 작성자가 다시 저장해야 합니다. PostgreSQL에서 초안 행을 잠그고 승인 결과와 감사 기록을 한 트랜잭션에 저장합니다.

역할별 접속 코드를 사용하므로 같은 역할을 맡은 직원 개개인을 식별할 수 없습니다. 실제 금융사 운영에 필요한 개인별 인증과 권한 회수, 보안 점검 및 규제 적합성 검토는 별도 과제입니다.

</details>

<details>
<summary><strong>04 · 자동 수집과 장애 대응</strong></summary>

[거래 일정](backend/src/main/kotlin/invest/Sessions.kt)은 2026~2028년의 미국 증시 휴장일과 조기 폐장일을 반영합니다. 뉴욕 시간으로 장 마감 15분 후부터 당일 종가를 사용하고, 30분 후 자동 수집합니다. 화면의 가격 기준일은 미국 거래일이며 수집 시각은 한국 시간입니다.

직원 수집과 예약 수집에서 일시적인 통신 오류나 필수 시세 누락이 발생하면 실패한 종목만 10초, 30초, 60초 간격으로 최대 세 번 재시도합니다. 수집 프로세스의 실행 제한은 165초입니다. 관리자는 실시간 알림과 종목별 시도 횟수를 확인하고 해당 월을 재수집할 수 있습니다.

서버 시작 시에도 누락된 수집 작업을 확인합니다. Cloud Run 인스턴스가 없거나 유휴 상태에서 CPU가 할당되지 않으면 정시 실행이 보장되지 않습니다. [Cloud Scheduler 및 Monitoring 설정](ops/cloud_config.py)은 준비했으며 외부 예약 작업과 알림 정책은 아직 적용하지 않았습니다.

</details>

<details>
<summary><strong>05 · 시스템 구조와 데이터 저장</strong></summary>

```mermaid
flowchart TD
    Staff["직원 웹 · JavaScript"] --> API["Spring Boot API"]
    Client["고객 웹 · Flutter"] --> API
    API --> Security["Spring Security · 접근 권한 확인"]
    Security --> Market["시세 수집 및 검증"]
    Security --> Reports["보고서 작성 및 승인"]
    Security --> Ops["운영 현황 및 감사 기록"]
    Market --> Python["Python · 시세 조회 및 통계 분석"]
    Python --> Yahoo["Yahoo Finance"]
    Reports --> Java["Java · 성과 계산"]
    Reports --> AI["Timely Router · 설명 작성 지원"]
    Market --> DB[("Cloud SQL · PostgreSQL")]
    Reports --> DB
    Ops --> DB
```

[데이터베이스 구조](backend/src/main/resources/schema.sql)에서 `etf_master`와 `investor_profiles`는 종목과 투자성향을 관리합니다. `market_periods`와 `monthly_holdings`는 월별 가격 기준일과 고객별 보유 수량을 저장합니다. `reports`는 고객과 기준월별로 한 건씩 관리하며, `ops_events`에는 작업 시각과 역할, 대상, 처리 결과를 남깁니다.

</details>

<details>
<summary><strong>06 · API 목록과 인증 방식</strong></summary>

Springdoc이 서버의 요청 경로와 자료형을 읽어 [OpenAPI 명세](https://invest-report-mtxza6mm3a-du.a.run.app/openapi)를 생성합니다. 업무 설명과 오류 조건은 코드에 명시합니다.

| 방식 | 배포된 경로 | 역할 |
|---|---|---|
| GET | `/api/health` | 서버 응답 확인. DB 상태는 별도 확인 |
| GET | `/api/market?month=2026-11` | 데모용 시세와 수집 시각 조회 |
| GET | `/api/admin/customers` | 고객과 보유 종목 조회 |
| GET | `/api/admin/reports` | 선택한 월의 보고서 조회 |
| GET | `/api/admin/history` | 수집·검토 이력과 가격 조회 |
| POST | `/api/admin/collect` | 시세 및 모의 보유 수량 수집 |
| POST | `/api/admin/reports/generate` | 초안 생성·재계산 |
| POST | `/api/admin/reports/review` | 설명 수정 또는 승인 |
| POST | `/api/admin/reports/ai` | AI 제안을 JSON으로 반환 |
| POST | `/api/admin/reports/ai/stream` | AI 제안을 SSE로 실시간 전송 |
| GET | `/api/me/reports` | 본인의 승인본 조회 |
| GET | `/api/me/reports/{customer}` | 고객 번호와 본인 일치 여부 확인 후 조회 |
| GET | `/api/etfs` | 종목 목록 조회 |
| POST | `/api/etfs/preview` | 데모에서 종목 변경 결과 확인 |
| POST | `/api/market/preview` | 선택한 종목의 시세와 모의 계좌 조회 |
| POST | `/api/market/analysis` | 변동성·상관관계·상승 지속성 분석 |
| GET | `/api/admin/role` | 로그인한 직원의 역할 확인 |
| POST | `/api/admin/etfs` | 종목 등록 및 변경 |
| GET | `/api/ops/status` | 운영 지표와 최근 수집 결과 조회 |
| GET | `/api/ops/audit` | 역할·기간·작업별 감사 기록 검색 |
| GET | `/api/ops/stream` | 수집 결과 실시간 알림 |
| POST | `/api/ops/run` | 스케줄러 전용 수집 요청 |

상태 확인, 종목 목록 및 공개 데모·분석 API는 로그인 없이 사용할 수 있습니다. 직원·고객·운영 API는 `X-Report-Key` 헤더로 인증합니다. 인증 실패는 401, 권한 부족은 403, 승인 상태 충돌은 409, 수집 검증 실패는 422로 구분합니다. Swagger에서 저장·승인 요청을 실행하면 서버 데이터가 변경됩니다.

</details>

<details>
<summary><strong>07 · AI 작성·검수·맞춤 설명과 SSE</strong></summary>

직원이 모의 고객의 초안을 검토할 때 사용하는 보조 기능입니다. 계산은 Java에서 수행하고, 언어 모델에는 수익률·비중·기여도 등 설명에 필요한 값을 전달하도록 구현했습니다.

| 기능 | 직원이 확인할 내용 |
|---|---|
| 보고서 작성 | 계산 결과를 바탕으로 작성된 문장을 편집란에 반영할지 결정 |
| 오류 검수 | 기준값과 대조되지 않는 숫자, 보장 표현, 손익 방향에 대한 경고 확인 |
| 맞춤 설명 | 일반 고객용 금액 변화와 전문가용 종목별 기여도 설명을 각각 검토 |

`POST /api/admin/reports/ai`는 완성된 JSON을 반환합니다. `POST /api/admin/reports/ai/stream`은 SSE로 문장을 나누어 전송합니다. 브라우저는 인증 헤더가 필요한 POST 요청을 위해 Fetch 스트림을 읽습니다. 완료 신호를 받기 전에는 초안을 반영할 수 없습니다. 중단 시 기존 입력을 유지하고, 외부 호출 실패 시 기본 문구로 대체합니다.

**검증 범위**　서버의 기본 AI 모드는 `mock`입니다. 실제 API를 호출하려면 `TIMELY_MODE=live`와 서버의 `TIMELY_API_KEY`가 필요합니다. [Timely Router](https://timelyrouter.ai/docs)로 초안, 검수, 쉬운 설명, 전문가 설명의 실시간 응답을 확인했습니다. 수치와 문맥의 정확성은 직원이 검토합니다.

AI 검수를 요청하면 담당자가 작성한 메모도 외부 API로 전송됩니다. 일부 민감정보 패턴을 차단하지만 완전한 익명화를 보장하지 않으므로 실제 고객 정보는 입력하지 않습니다.

</details>

<details>
<summary><strong>08 · 빌드, 배포 및 로컬 실행</strong></summary>

```mermaid
flowchart LR
    Code["소스 코드"] --> Git["GitHub · 버전 기록"]
    Git --> Flutter["Flutter 웹 빌드"]
    Flutter --> Gradle["Gradle · Spring Boot JAR"]
    Gradle --> Build["GitHub Actions · Docker"]
    Python["Python 수집기"] --> Build
    Build -->|운영 저장소에서만 배포| Registry["Artifact Registry"]
    Registry --> Run["Cloud Run · 서울"]
    Run --> DB[("Cloud SQL · PostgreSQL 17")]
```


[GitHub Actions](.github/workflows/ci.yml)는 푸시와 PR에서 테스트와 이미지 빌드를 실행합니다. 운영 저장소에서는 `main`의 최신 커밋이 병합된 PR과 일치할 때만 배포합니다. Cloud Run에 운용·승인 담당자용 Secret이 연결됐는지 확인한 후 검증한 이미지를 배포하고 `/api/health` 응답을 검사합니다. Cloud SQL 연결은 관리자 화면에서 별도로 확인합니다.

**Windows 로컬 실행**　개발 PC의 [실행 스크립트](backend/run-local.ps1)는 JDK 21, Gradle, PostgreSQL 17의 경로를 참조합니다. 다른 PC에서는 [DB 초기화 스크립트](backend/local-db.ps1)의 PostgreSQL 경로를 조정하고 Flutter 및 Python을 PATH에 등록합니다. 프로젝트 최상위 폴더에서 PowerShell로 실행합니다.

```powershell
Set-Location customer-app
flutter pub get
flutter test
flutter build web --no-web-resources-cdn
Set-Location ..
.\server.cmd
```

서버가 시작되면 [직원 화면](http://127.0.0.1:18082/), [고객 화면](http://127.0.0.1:18082/app/index.html), [Swagger](http://127.0.0.1:18082/swagger-ui.html)를 엽니다. `%LOCALAPPDATA%\InvestReport` 폴더에서 관리자·고객 코드는 `access.txt`, 운용·승인 담당자 코드는 `staff-access.txt`로 확인합니다. 새 DB에서는 먼저 시세를 수집하고 보고서를 생성합니다.

별도 로컬 시연 환경에서는 [역할 선택 스크립트](ops/preview.ps1)를 사용합니다. 이 스크립트는 개발 PC의 `invest_ops_preview` 데이터베이스와 18087 포트를 사용합니다. 이 환경의 **로컬 DB 로그인 (개발용)** 메뉴는 별도 데이터베이스를 사용합니다. 공개 데모의 역할 선택과는 독립적으로 작동합니다.

</details>

<a id="ci-checks"></a>

<details>
<summary><strong>09 · 자동화 테스트 22개, Java 계산 검증과 배포 이력</strong></summary>

#### 코드가 바뀔 때마다 무엇을 확인하나요?

[GitHub Actions](.github/workflows/ci.yml)는 브랜치에 코드를 올리거나 변경 사항을 병합해 달라는 요청(PR)을 보내면 테스트를 실행합니다. 아래는 공개 버전의 검증 범위입니다.

| 영역 | 테스트 수 | 대표 사례와 통과 기준 |
|---|---:|---|
| Python 시세 수집·분석 | 10개 | [종가 선택](data-collector/test_collector.py) 시 장중 가격을 제외합니다. [재수집](data-collector/test_operations.py) 중 오래된 가격으로 빈칸을 채우지 않습니다. [상관관계 분석](data-collector/test_analytics.py)에서는 모든 종목에 같은 날짜의 수익률을 사용합니다. |
| Kotlin 서버 | 8개 | [보고서 API](backend/src/test/kotlin/invest/ReportTest.kt)는 운용 담당자의 승인과 타인의 보고서 조회를 거부합니다. [AI 응답 처리](backend/src/test/kotlin/invest/TimelyLinesTest.kt)는 전송이 끝날 때까지 문장을 확정하지 않습니다. |
| [JavaScript 공개 데모](backend/src/test/js/demo-roles.test.cjs) | 2개 | 같은 탭에서 역할을 바꿔도 저장한 초안만 승인할 수 있습니다. 시세 갱신에 실패하면 다시 수집할 때까지 승인을 막습니다. |
| [Flutter 고객 앱](customer-app/test/report_test.dart) | 2개 | 평가액 200달러 중 SPY가 100달러이면 비중을 50.0%로 표시합니다. 고객이 쉬운 설명과 전문가 설명을 각각 펼쳐 볼 수 있습니다. |

**Java 수익률 계산**　[계산 검증](backend/src/test/java/invest/CalculatorTest.java)은 Gradle이 별도로 실행하므로 22개에 포함하지 않았습니다. 가상 포트폴리오의 평가액이 1,000달러에서 1,046달러로 늘고 SPY가 10.00% 오르면 수익률은 +4.60%, 초과수익률은 −5.40%p여야 합니다.

**시세 누락과 복구**　[서버 통합 테스트](backend/src/test/kotlin/invest/ReportTest.kt)에서는 정상 시세 6건 중 GLD 종가 1건을 빼고 다시 수집합니다. 기존 가격 6건과 초안을 그대로 유지하고 새 보고서 생성과 승인을 모두 거부해야 합니다. 정상 시세를 다시 받으면 두 작업이 모두 성공해야 테스트를 통과합니다.

#### 자동 배포와 실제 화면 확인

비공개 운영 저장소에서 PR 7을 배포하기까지 GitHub Actions 실행 23회가 모두 성공했습니다. 작업 브랜치 푸시 9회와 PR 검사 7회에서는 빌드까지 진행했고, `main` 병합 7회에서는 Cloud Run 배포까지 완료했습니다. 배포 후 자동 검사는 서버 상태 API의 `UP` 응답을 확인합니다.

다음 항목은 배포 후 실제 서비스에서 별도로 확인했습니다.

| 배포 버전 | 확인한 결과 |
|---|---|
| 운영 PR 6 · 공개 데모 역할 전환 | 고객 B의 설명을 저장하고 승인한 뒤 고객 앱에서 같은 문구를 확인했습니다. 관리자 화면에는 두 역할의 작업이 각각 남았습니다. |
| 운영 PR 4 · 기간 표시 | 직원 화면에서 2026년 11월을 선택해 표시 기간이 2026-10-30 ~ 2026-11-30인지 확인했습니다. |
| 운영 PR 3 · 운영 기능 | 직원 세 역할과 고객 다섯 명의 인증 및 DB 연결을 확인했습니다. |

[개별 테스트의 입력과 기대 결과, 버전별 실행 기록 및 검증 한계](DEVELOPMENT.md#ci-evidence)

</details>

## 향후 개선 과제

- **운영 안정성** — 외부 예약 수집과 장애 알림을 연결하고, 배포 후 업무 API 점검과 이전 버전 복구를 검증합니다.
- **접근 통제** — 직원 개인별 인증을 도입하고 권한 변경·회수 이력을 관리합니다.
- **성과 검증** — 증권사 테스트 환경에서 잔고를 대조하고 배당과 입출금을 반영한 수익률을 별도로 산출합니다.
- **AI 품질 평가** — 수치 오류와 과장 표현을 포함한 사례로 탐지율과 오탐률을 측정합니다.

## 개발 참여 범위

보고서 업무 흐름과 검증 기준을 정하고, Google Cloud에서 배포 상태를 확인했습니다. Cloud SQL Studio에서 조회한 고객별 보고서와 관리자 화면을 직접 대조했습니다. 코드 작성, 리팩토링, 자동 테스트 및 배포에는 Codex를 활용했습니다. [개발 기록](DEVELOPMENT.md)에 문제별 설계 판단과 검증 결과를 정리했습니다.
