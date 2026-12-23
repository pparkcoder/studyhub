# StudyMap (studyhub)

> 스터디카페 좌석 예약과 자연어 검색을 제공하는 백엔드 서버

"강남에 지금 열려 있는 조용한 스터디카페"처럼 문장으로 검색하면, Claude가 지역·키워드·영업 여부 조건을 뽑아 카페를 찾아 줍니다. 원하는 좌석은 시간 단위로 예약할 수 있습니다.

| 기간 | 인원 | 역할 | 블로그 |
| --- | --- | --- | --- |
| 2026.07 ~ 진행 중 | 1명 | 백엔드 설계·개발·성능 측정 | [pparkcoder.tistory.com](https://pparkcoder.tistory.com/category/%EA%B0%9C%EB%B0%9C%EC%A7%84%ED%96%89%EB%AA%A9%EB%A1%9D/%EC%8A%A4%ED%84%B0%EB%94%94%EC%B9%B4%ED%8E%98%20%ED%86%B5%ED%95%A9%20%EC%A1%B0%ED%9A%8C%20%ED%94%8C%EB%9E%AB%ED%8F%BC)|

<br>

## 핵심 성과

| 내용 | 결과 |
| --- | --- |
| **동시 예약 중복 문제 발견과 수정**: 비관적 락이 있는데도 100명 동시 예약에서 중복 예약 발생. 원인이 MySQL REPEATABLE READ의 스냅샷 시점임을 밝히고 격리 수준 수정 | 성공 **10건 → 1건** |
| **검색 응답 시간 개선**: 측정으로 원인을 좁혀, 응답의 좌석 수 하나를 위해 엔티티 3만 4천 개를 불러오던 지연 로딩을 집계 쿼리로 변경 | **434.92ms → 58.86ms** (약 86.5% 감소) |
| **LLM 검색의 비용·장애 통제**: 조건 캐시, 회원별 호출 제한, Claude 장애 시 규칙 기반 대체 경로 | 캐시 적중 시 **1.18s → 28.31ms**, 장애 시에도 모든 요청 200 응답 |
| **모듈 경계를 테스트로 강제**: 모듈형 모놀리스 + port/adapter, 규칙 위반 시 빌드 실패 | ArchUnit 규칙 **11개** |

모든 수치는 k6로 측정했고, 측정 환경·방법·원시 결과를 [블로그](#성능-측정과-개선)와 [`perf/`](perf) 폴더에 남겼습니다.

<br>

## 목차

1. [프로젝트 배경](#프로젝트-배경)
2. [주요 기능](#주요-기능)
3. [아키텍처](#아키텍처)
4. [성능 측정과 개선](#성능-측정과-개선)
5. [문제 해결](#문제-해결)
6. [기술적 의사결정](#기술적-의사결정)
7. [기술 스택](#기술-스택)
8. [API](#api)
9. [실행 방법](#실행-방법)
10. [테스트](#테스트)
11. [배포](#배포)

<br>

## 프로젝트 배경

회사에서는 사내 업무 시스템을 개발했지만, 동시성 제어, 캐시, 모듈 경계 설계를 직접 다룰 기회는 적었습니다. 이 프로젝트에서는 이런 주제를 **"구현했다"에서 끝내지 않고, 측정해서 문제를 찾고 숫자로 개선을 확인하는 것**을 목표로 삼았습니다.

- 예약: 여러 사용자가 같은 좌석을 동시에 노리는 상황을 실제로 만들어 검증
- 검색: 캐시 적중·미적중을 나눠 측정하고, 미적중 경로를 개선
- AI 검색: LLM을 붙이되 비용과 장애가 서비스 전체로 번지지 않게 설계

<br>

## 주요 기능

| 영역 | 기능 |
| --- | --- |
| 회원·인증 | 회원가입, 로그인, 토큰 재발급, 로그아웃, 탈퇴 (탈퇴는 비밀번호 재확인, 진행 중인 예약이 있으면 거절) |
| 카페 (사장님) | 카페 등록·수정·삭제, 이미지 목록 저장, 좌석 추가·상태 변경·삭제. 주소만 입력하면 카카오 주소 검색 API로 지역·시군구 코드·좌표를 자동 추출 |
| 카페 검색 | 지역·키워드 검색, 지금 영업 중 필터, 상세 조회 |
| 예약 | 당일 좌석 예약(1·2·4·6·8·12시간), 좌석 이동, 취소, 오늘 예약·전체 이력 조회. 같은 카페에서 회원당 진행 중인 예약 1건 |
| AI 검색 | 자연어 문장 → Claude가 검색 조건 추출 → 서버가 조건 검증 후 카페 검색 |

<br>

## 아키텍처

### 모듈형 모놀리스

하나의 애플리케이션 안에서 도메인을 모듈로 나누고, 모듈 사이의 의존을 규칙으로 제한했습니다.

```mermaid
flowchart LR
    M[member]
    C[cafe]
    R[reservation]
    A[ai.search]
    COMMON[(common<br>보안·예외·설정)]

    R -- "port<br>회원 검증" --> M
    R -- "port<br>좌석 검증·카페 락·카페 정보" --> C
    M -- "port<br>진행 중 예약 조회" --> R
    C -- "port<br>사장님 검증" --> M
    A -- "port<br>지역 목록·카페 검색" --> C

    M --> COMMON
    C --> COMMON
    R --> COMMON
    A --> COMMON
```

- 모듈은 `common`에만 직접 의존합니다.
- 다른 모듈의 기능이 필요하면, **필요한 쪽 모듈에 `port` 인터페이스를 정의**하고 제공하는 쪽 모듈의 `adapter` 패키지에서 구현합니다.
  - 예: 예약 모듈은 `reservation.port.CafeLockPort`로 카페 락을 요청하고, 구현은 `cafe.adapter.CafeLockPortImpl`이 맡습니다.
- 모듈 사이에서는 엔티티를 직접 참조하지 않고 id로 연결합니다. 예약은 회원·카페·좌석을 `memberId`, `cafeId`, `seatId`로 저장합니다.
- **규칙은 ArchUnit 테스트 11개로 검증합니다.** 다른 모듈의 서비스나 엔티티를 직접 참조하면 테스트가 실패합니다.
  - AI 라이브러리(Spring AI, Anthropic SDK)는 `ai.search.adapter`에서만, 카카오 응답 형식은 `cafe.adapter`에서만 쓸 수 있게 했습니다. 외부 기술을 바꿔도 어댑터 하나만 고치면 됩니다.

### AI 검색 요청 흐름

```mermaid
flowchart TD
    Q[검색 문장] --> CACHE{조건 캐시<br>Redis, 1일}
    CACHE -- 적중 --> V
    CACHE -- 미적중 --> LIMIT{회원별 하루<br>호출 20회 이내?}
    LIMIT -- 초과 --> E[429 응답]
    LIMIT -- 이내 --> LLM[Claude로 조건 추출]
    LLM -- 성공 --> SAVE[조건 캐시 저장] --> V
    LLM -- 실패 --> RULE[규칙 기반 추출] --> V
    V[서버 검증<br>등록된 지역 목록과 대조] --> S[카페 검색<br>검색 캐시 사용]
```

### ERD

```mermaid
erDiagram
    MEMBER {
        bigint id PK
        varchar username UK
        varchar nickname
        varchar email
        varchar password
        enum role "MEMBER, OWNER"
        enum status
    }
    CAFE {
        bigint id PK
        varchar name
        varchar address
        varchar region "예: 서울 강남구"
        varchar region_code "시군구 코드"
        double latitude
        double longitude
        time open_time
        time close_time
        bigint owner_id "회원 id"
        enum status
    }
    SEAT {
        bigint id PK
        bigint cafe_id FK
        varchar seat_number
        enum status
    }
    CAFE_IMAGE {
        bigint id PK
        bigint cafe_id FK
        varchar image_url
        int sort_order
    }
    RESERVATION {
        bigint id PK
        bigint member_id "회원 id"
        bigint cafe_id "카페 id"
        bigint seat_id "좌석 id"
        bigint previous_seat_id "좌석 이동 전 좌석"
        datetime start_time
        datetime end_time
        enum duration
        enum status
    }
    CAFE ||--o{ SEAT : has
    CAFE ||--o{ CAFE_IMAGE : has
    MEMBER ||..o{ CAFE : "owner_id"
    MEMBER ||..o{ RESERVATION : "member_id"
    SEAT ||..o{ RESERVATION : "seat_id"
```

- 실선은 JPA 연관관계(같은 모듈 안), 점선은 id로만 연결한 관계(모듈 사이)입니다.

<br>

## 성능 측정과 개선

기능을 구현한 뒤 k6로 주요 API를 측정하고, 측정에서 드러난 문제를 개선했습니다.

**측정 환경**: 로컬, 측정 전용 DB, 카페 10,000개(지역 10개 × 1,000개) · 좌석 300,000개 · 이미지 30,000개. 가상 사용자 1명이 순차 요청하고, 3회 측정해 med·p95 각각의 가운데 값을 대표값으로 썼습니다. 동시 예약은 100명이 동시에 요청했습니다.

| 항목 | 개선 전 | 개선 후 | 비고 |
| --- | --- | --- | --- |
| 카페 검색 (캐시 미적중, 결과 1,000개) | med 434.92ms / p95 487.86ms | **med 58.86ms / p95 69.94ms** | **약 86.5% 감소** |
| 카페 검색 쿼리 수 / 엔티티 로딩 수 | 21번 / 34,000개 | **3번 / 1,000개** | 좌석·이미지 값을 DB에서 집계 |
| 같은 좌석 동시 예약 (100명) | **10건 성공** (중복 예약) | **1건 성공** | 격리 수준 수정 |
| 카페 검색 캐시 | 미적중 med 58.86ms | 적중 med 10.16ms | Redis |
| 카페 상세 조회 캐시 | 미적중 med 4.25ms | 적중 med 0.671ms | 약 84% 감소 |
| AI 검색 조건 캐시 | Claude 호출 med 1.18s | 캐시 적중 med 28.31ms | 약 97.6% 감소 |
| AI 검색 Claude 장애 시 | - | 대체 경로 med 492.28ms | 모든 요청 200 응답 |

| 블로그 | 내용 |
| --- | --- |
| [성능 측정 1 - 측정 환경 구성](https://pparkcoder.tistory.com/118) | 측정 전용 DB, 재귀 CTE로 측정 데이터 생성, k6 사용법과 측정 기준 |
| [성능 측정 2 - 상세 조회·검색 캐시 효과](https://pparkcoder.tistory.com/120) | 캐시 미적중·적중 측정 설계, 검색 미적중 435ms 발견 |
| [성능 측정 3 - 동시 예약과 중복 예약 개선](https://pparkcoder.tistory.com/121) | 100명 동시 예약에서 10건 성공, REPEATABLE READ 스냅샷 원인 분석 |
| [성능 측정 4 - AI 검색 응답 시간](https://pparkcoder.tistory.com/122) | Claude 호출, 조건 캐시, 대체 경로 측정 |
| [성능 측정 5 - 검색 캐시 미적중 개선](https://pparkcoder.tistory.com/123) | 구간 측정 → 통계 확인 → 실험으로 원인 확정 |

<br>

## 문제 해결

### 1. 비관적 락이 있는데도 같은 좌석에 예약이 10건 성공 · [블로그](https://pparkcoder.tistory.com/121)

| | |
| --- | --- |
| **문제** | 카페 단위 비관적 락(`SELECT ... FOR UPDATE`)을 걸었는데, 100명이 같은 좌석·시간으로 동시에 예약하자 10건이 성공했습니다. DB 연결 수를 5로 줄이자 성공도 5건이 되었습니다. |
| **원인** | MySQL의 기본 격리 수준(REPEATABLE READ)은 트랜잭션의 **첫 일반 조회 시점에 만든 스냅샷**을 끝까지 읽습니다. 예약 로직은 락을 얻기 전에 회원·좌석을 조회했기 때문에 스냅샷이 락보다 먼저 정해졌고, 락을 얻은 뒤의 중복 확인이 앞 트랜잭션이 커밋한 예약을 보지 못했습니다. 동시에 스냅샷을 만들 수 있는 트랜잭션 수가 DB 연결 수라서, 성공 건수가 연결 수와 같았습니다. |
| **해결** | 예약·좌석 이동에 `@Transactional(isolation = Isolation.READ_COMMITTED)`를 지정했습니다. 조회마다 최신 스냅샷을 읽으므로 락 이후의 중복 확인이 최신 상태를 봅니다. 기존 락은 그대로 활용하고, 빠져 있던 조건 하나만 보완했습니다. |
| **결과** | 같은 측정에서 성공 **10건 → 1건** |

### 2. 좌석 수 하나를 위해 엔티티 3만 4천 개를 불러오던 검색 · [블로그](https://pparkcoder.tistory.com/123)

| | |
| --- | --- |
| **문제** | 결과 1,000개 검색이 캐시 적중 시 11ms, 미적중 시 435ms였습니다. |
| **원인** | StopWatch로 구간을 나누자 응답 변환이 전체의 84~89%였습니다. Hibernate 통계로는 쿼리가 21번(배치 조회로 N+1은 이미 막혀 있음)이었지만 **엔티티 34,000개**가 만들어지고 있었습니다. 응답에 넣을 좌석 수와 대표 이미지를 구하려고 호출한 `getSeats().size()`, `getImages().isEmpty()`가 좌석 30,000개와 이미지 3,000개를 모두 지연 로딩했습니다. 이 부분만 빼고 재측정해 원인을 확정했습니다. |
| **해결** | 좌석 수는 `GROUP BY` 집계로, 대표 이미지는 `sort_order` 최솟값 조회로 DB에서 계산했습니다. 카페 id 목록으로 묶어 조회하므로 카페 수와 상관없이 쿼리는 3번입니다. |
| **결과** | med **434.92ms → 58.86ms**, 쿼리 21 → 3번, 엔티티 로딩 34,000 → 1,000개 |

### 3. Redis 장애 시 로그아웃한 토큰이 통과할 수 있는 문제

| | |
| --- | --- |
| **문제** | Redis가 멈추자 토큰 블랙리스트 확인에서 예외가 났고, 클라이언트는 원인과 다른 401을 받았습니다. |
| **판단** | 확인하지 못한 토큰을 통과시키면 Redis 장애 동안 로그아웃한 토큰을 다시 쓸 수 있습니다. 그래서 **확인에 실패하면 요청을 막는 쪽**을 택했습니다. |
| **해결** | 인증 필터에서 `DataAccessException`을 잡아 503 응답 후 필터 체인을 중단하고, `/error`를 허용해 오류 응답이 401로 바뀌지 않게 했습니다. 필터가 서블릿 필터로 한 번 더 등록되던 문제도 함께 막았습니다. 서비스 계층의 Redis 예외는 전역 예외 처리기에서 503으로 바꿨습니다. |

### 4. 외부 API 응답을 기다리며 DB 연결을 붙잡던 문제

| | |
| --- | --- |
| **문제** | 카페 등록·수정에서 카카오 주소 검색 API를 트랜잭션 안에서 호출했습니다. 응답이 늦어지면 최대 약 5초(연결 2초 + 읽기 3초) 동안 DB 연결을 붙잡게 됩니다. |
| **해결** | 등록은 저장이 `save()` 한 번(cascade 포함)이라 메서드의 `@Transactional`을 제거했습니다. 수정은 `TransactionTemplate`으로 조회·변경·캐시 버전 증가만 트랜잭션으로 묶고, 카카오 호출은 트랜잭션 밖에서 합니다. `open-in-view: false`를 전제로 한 구조입니다. |

<br>

## 기술적 의사결정

| 주제 | 선택 | 이유 |
| --- | --- | --- |
| 아키텍처 | 모듈형 모놀리스 + port/adapter | 1인 개발에 MSA는 운영 부담이 큽니다. 대신 모듈 경계를 코드와 테스트로 지켜 두어, 필요하면 모듈 단위로 분리할 수 있게 했습니다. |
| 예약 동시성 | 카페 단위 비관적 락 | 처음에는 좌석 단위 락이었습니다. "같은 카페에서 회원당 진행 중인 예약 1건" 규칙까지 지키려면 같은 카페의 다른 좌석 예약도 직렬화해야 해서 카페 단위로 바꿨습니다. 좌석 예약은 충돌이 잦은 작업이라 재시도가 필요한 낙관적 락보다 비관적 락이 맞다고 판단했습니다. |
| 격리 수준 | 예약·좌석 이동만 READ COMMITTED | 락으로 순서는 이미 보장되므로, 필요한 것은 "락 이후 조회가 최신 커밋을 본다"는 조건뿐입니다. 락을 맨 앞으로 옮기는 방법은 MySQL의 스냅샷 생성 시점에 기대므로 코드만 봐서는 의도가 드러나지 않고, 잠금 조회는 범위 조건에서 갭 락이 걸려 데드락 위험이 커집니다. |
| 검색 캐시 무효화 | 캐시 키에 버전 번호 | 카페 하나가 바뀌면 어떤 검색 결과가 영향을 받는지 알 수 없습니다. 패턴으로 키를 찾아 지우는 대신 버전 번호를 1 올려 이전 키 전체를 쓰지 않게 하고, 이전 키는 10분 만료로 자연스럽게 사라지게 했습니다. 버전은 커밋 이후(`afterCommit`)에만 올립니다. |
| Redis 장애 대응 | 기능마다 다르게 | 토큰 블랙리스트는 확인 실패 시 **차단**(보안), 검색 캐시는 실패 시 **DB 조회로 대체**(가용성), AI 호출 제한은 확인 실패 시 **허용**(검색 제공이 더 중요)합니다. |
| LLM 사용 범위 | 조건 추출만 Claude, 검색은 DB | LLM에는 문장을 조건으로 바꾸는 일만 맡기고, 결과는 서버가 등록된 지역 목록으로 다시 검증합니다. LLM이 없는 카페를 만들어 내거나, LLM 장애가 검색 장애로 번지지 않게 하기 위해서입니다. 단순한 조건 추출이라 가장 작은 모델(`claude-haiku-4-5`)을 썼습니다. |
| HTTP 클라이언트 | `RestClient` | `RestTemplate`은 Spring Framework 7에서 사용 중단 예정이고, `WebClient`는 리액티브 스택이 필요합니다. 동기 방식인 이 프로젝트에는 `RestClient`가 맞습니다. |
| Refresh Token | Redis에 SHA-256 해시로 저장 | 저장소가 노출되어도 원문 토큰을 쓸 수 없고, 만료 시간을 Redis TTL로 관리합니다. 재발급할 때마다 교체하고, 저장된 값과 다른 토큰이 오면 저장된 토큰을 삭제합니다. |

<br>

## 기술 스택

| 분류 | 기술 |
| --- | --- |
| Language / Framework | Java 17, Spring Boot 4.1, Spring Security, Spring Data JPA, QueryDSL |
| Database / Cache | MySQL 8.0 (로컬·테스트), MySQL 8.4 (RDS), Redis 7 |
| AI / 외부 API | Spring AI (Anthropic Claude `claude-haiku-4-5`), 카카오 로컬 API |
| 인증 | JWT (jjwt 0.13) |
| Test / Quality | JUnit 5, ArchUnit, k6 (성능 측정) |
| Infra / CI·CD | Docker, Docker Compose, AWS (EC2, RDS), GitHub Actions, GHCR, Flyway |
<!--
<br>

## API

<details>
<summary>API 목록 보기 (20개)</summary>

| 메서드 | 경로 | 설명 | 인증 |
| --- | --- | --- | --- |
| POST | `/member/signup` | 회원가입 | - |
| POST | `/member/withdraw` | 탈퇴 | 필요 |
| POST | `/auth/login` | 로그인 (Access Token, Refresh Token 발급) | - |
| POST | `/auth/refresh` | 토큰 재발급 | - |
| POST | `/auth/logout` | 로그아웃 (Access Token 블랙리스트 등록) | 필요 |
| GET | `/cafe?region=&keyword=&openNow=` | 카페 검색 | - |
| GET | `/cafe/{cafeId}` | 카페 상세 조회 | - |
| POST | `/cafe` | 카페 등록 (사장님) | 필요 |
| PUT | `/cafe/{cafeId}` | 카페 수정 (사장님) | 필요 |
| DELETE | `/cafe/{cafeId}` | 카페 삭제 (사장님) | 필요 |
| PUT | `/cafe/{cafeId}/images` | 이미지 목록 저장 (사장님) | 필요 |
| POST | `/cafe/{cafeId}/seats` | 좌석 추가 (사장님) | 필요 |
| PATCH | `/cafe/{cafeId}/seats/{seatId}` | 좌석 상태 변경 (사장님) | 필요 |
| DELETE | `/cafe/{cafeId}/seats/{seatId}` | 좌석 삭제 (사장님) | 필요 |
| POST | `/reservation` | 좌석 예약 | 필요 |
| PATCH | `/reservation/{reservationId}/seat` | 좌석 이동 | 필요 |
| DELETE | `/reservation/{reservationId}` | 예약 취소 | 필요 |
| GET | `/reservation/my` | 오늘 내 예약 | 필요 |
| GET | `/reservation/my/history` | 전체 예약 이력 | 필요 |
| POST | `/ai-search` | 자연어 카페 검색 | 필요 |

</details>
-->
<br>

## 실행 방법

<details>
<summary>로컬 실행 방법 보기</summary>

**1. MySQL, Redis 실행**

```bash
docker compose -f docker/docker-compose.yml up -d
```

**2. 환경변수 설정**

| 이름 | 설명 | 필수 |
| --- | --- | --- |
| `ANTHROPIC_API_KEY` | Claude API 키 (AI 검색) | 필수 |
| `KAKAO_REST_API_KEY` | 카카오 REST API 키 (카페 주소 검색) | 필수 |
| `JWT_SECRET` | JWT 서명 키 (32바이트 이상). 없으면 로컬 개발용 기본값 사용 | 선택 |

**3. 애플리케이션 실행**

```bash
./gradlew bootRun
```

**성능 측정 (선택)**

측정 전용 DB(`studyhub_perf`)를 만들고 [`perf/seed.sql`](perf/seed.sql)로 측정 데이터를 넣은 뒤, perf 프로필로 실행합니다. 자세한 절차는 [성능 측정 1편](https://pparkcoder.tistory.com/118)에 정리했습니다.

```bash
./gradlew bootRun --args='--spring.profiles.active=perf'
k6 run -q perf/cafe-search.js
```

</details>
<!--
<br>

## 테스트

> 테스트 코드 작성 단계가 끝나면 정리할 예정입니다.

현재 포함된 테스트
- `ModuleDependencyTest`: ArchUnit으로 모듈 경계 규칙 11개 검증
-->
<br>

## 배포

AWS(EC2, RDS)에 Docker로 배포하고, GitHub Actions로 테스트부터 배포까지 자동화했습니다. `main`에 푸시하면 테스트 → 이미지 빌드 → EC2 배포 → 헬스 체크가 차례로 실행됩니다.

### 배포 구조

```mermaid
flowchart LR
    DEV[개발자<br>main에 push]

    subgraph GA[GitHub Actions]
        TEST[test<br>Gradle 테스트] --> BUILD[Docker 이미지 빌드]
    end

    GHCR[(GHCR<br>이미지 저장소)]

    subgraph EC2[AWS EC2 - Docker Compose]
        APP[studyhub-app<br>Spring Boot]
        REDIS[(studyhub-redis<br>Redis 7)]
    end

    RDS[(AWS RDS<br>MySQL 8.4)]

    DEV --> TEST
    BUILD -- "이미지 push" --> GHCR
    BUILD -- "SSH 접속<br>compose pull + up" --> APP
    GHCR -. "이미지 pull" .-> APP
    APP --> REDIS
    APP --> RDS
```

| 구성 | 내용 |
| --- | --- |
| 서버 | EC2 (Ubuntu 24.04, t3.small), Docker Compose로 앱과 Redis 실행 |
| DB | RDS MySQL 8.4. 앱 서버와 분리해 서버를 바꿔도 데이터가 유지됩니다. 스키마는 앱 시작 시 Flyway가 적용합니다 |
| Redis | EC2의 컨테이너 (`redis:7-alpine`) |
| 이미지 저장소 | GHCR (GitHub Container Registry) |
| CI/CD | GitHub Actions ([`.github/workflows/deploy.yml`](.github/workflows/deploy.yml)) |
| 설정 | `prod` 프로필, 환경변수로 주입 ([`docker/docker-compose.prod.yml`](docker/docker-compose.prod.yml)) |
| 상태 확인 | Spring Actuator `/actuator/health` |

<br>

### CI/CD 흐름

1. **트리거**: `main` 푸시 시 전체 흐름이 실행되고, PR은 테스트만 실행합니다.
2. **test**: `./gradlew test`를 실행합니다. 테스트가 Testcontainers로 MySQL과 Redis를 직접 띄우고 테스트용 더미 키를 쓰기 때문에, 실행 환경에 DB나 시크릿을 따로 준비하지 않습니다.
3. **이미지 빌드·푸시**: EC2에 맞춰 `linux/amd64`로 빌드하고, `latest`와 커밋 해시 두 개의 태그로 GHCR에 올립니다.
4. **EC2 배포**: SSH로 접속해 compose 파일을 전송하고, 방금 푸시한 커밋 해시를 `IMAGE_TAG`로 넘겨 `docker compose pull`, `up -d`를 실행합니다. 쓰지 않는 이전 이미지는 지웁니다.
5. **헬스 체크**: 5초 간격으로 최대 30번 `/actuator/health`가 `UP`인지 확인하고, 끝까지 `UP`이 아니면 배포를 실패로 처리합니다.

첫 실행 기준으로 test는 약 2분, deploy는 약 3분(이미지 빌드 약 1분 40초, 빌드 캐시 없음) 걸렸습니다.

<br>

### 배포 설계에서 신경 쓴 점

| 주제 | 선택 | 이유 |
| --- | --- | --- |
| 이미지 태그 | 커밋 해시 + `latest` | 서버에서 실행 중인 버전이 어느 커밋인지 바로 확인할 수 있고, 이전 해시로 `IMAGE_TAG`를 바꿔 되돌릴 수 있습니다. |
| 비밀 값 | GitHub Secrets, EC2의 `.env`(권한 600) | API 키와 DB 비밀번호는 저장소, 이미지, 로그에 남기지 않습니다. 워크플로 파일은 공개되므로 값은 이름으로만 참조합니다. |
| 배포용 SSH 키 | CI 전용 키를 새로 발급 | 내 접속 키와 분리해, 문제가 생기면 이 키만 서버에서 지우면 됩니다. |
| GHCR 로그인 | 실행마다 발급되는 `GITHUB_TOKEN` | 개인 액세스 토큰을 저장하지 않아도 됩니다. 푸시 권한은 배포 job에만 줍니다. |
| DB 스키마 | Flyway | 앱 시작 시 마이그레이션이 적용되어 서버에서 SQL을 직접 실행하지 않습니다. |
| 배포 확인 | 헬스 체크 반복 확인 | 컨테이너가 떠 있어도 앱이 `UP`이 아니면 배포를 실패로 처리합니다. |

<br>

### 한계와 개선 방향

- **22번 포트 개방**: GitHub 러너의 IP가 고정되어 있지 않아 SSH 포트를 `0.0.0.0/0`으로 열었습니다. 대신 비밀번호 로그인을 끄고 배포 전용 키로만 접속하게 했습니다. 실무라면 SSH 포트를 열지 않는 방식(AWS Systems Manager 등)으로 바꿀 수 있습니다.
- **단일 서버**: 서버 1대에서 컨테이너를 교체하므로 배포 순간 짧은 중단이 있습니다. 무중단 배포와 여러 대 배포는 구성하지 않았습니다.
- **도메인·HTTPS 없음**: `http://<EC2 퍼블릭 IP>:8080`으로 접속합니다. 퍼블릭 IP는 EC2를 중지했다 켜면 바뀔 수 있어 README에 적지 않았습니다.

<details>
<summary>배포 설정 항목 보기</summary>

**GitHub Secrets** (배포 job에서 사용)

| 이름 | 설명 |
| --- | --- |
| `EC2_HOST` | EC2 퍼블릭 IP |
| `EC2_USER` | EC2 접속 사용자 |
| `EC2_SSH_KEY` | 배포 전용 SSH 비밀키 |

**EC2의 `.env`** (compose가 컨테이너에 주입)

| 이름 | 설명 |
| --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | RDS 접속 정보 |
| `JWT_SECRET` | JWT 서명 키 |
| `ANTHROPIC_API_KEY` | Claude API 키 |
| `KAKAO_REST_API_KEY` | 카카오 REST API 키 |

</details>

<br>

### 배포 블로그

| 블로그 | 내용 |
| --- | --- |
| [Docker 1~3](https://pparkcoder.tistory.com/링크) | 애플리케이션 컨테이너화 |
| [AWS 1 - 인프라 구성](https://pparkcoder.tistory.com/링크) | EC2, RDS, 보안 그룹 구성 |
| [AWS 2 - 첫 배포](https://pparkcoder.tistory.com/링크) | GHCR 푸시, EC2 수동 배포, Flyway 적용 |
| [AWS 3 - GitHub Actions로 CI/CD 구성하기](https://pparkcoder.tistory.com/링크) | 워크플로 작성, Secrets와 배포용 SSH 키 |
| [AWS 4 - 이전 CI/CD 방식과 비교](https://pparkcoder.tistory.com/링크) | S3 + CodeDeploy 방식과의 차이 |
