# Breezy Weather + 기상청(KMA) · 에어코리아 커스텀 빌드

[![Build KMA APK](https://github.com/kksshh231-debug/breezy-weather/actions/workflows/build-kma.yml/badge.svg)](https://github.com/kksshh231-debug/breezy-weather/actions/workflows/build-kma.yml)

이 저장소는 [Breezy Weather](https://github.com/breezy-weather/breezy-weather)(LGPL-3.0)를 개조해
**대한민국 기상청 공식 API**와 **한국환경공단 에어코리아 대기질 API**를 앱에 직접 붙인 포크입니다.
공식 앱에는 한국 소스가 없어 Open-Meteo 같은 해외 중계 데이터를 쓰지만, 이 빌드는 기상청 원자료를 그대로 받아옵니다.

## 추가된 것

- **날씨 소스 "기상청 (대한민국)"** (`id = kma`)
  - 현재 날씨: 초단기실황 `getUltraSrtNcst` (기온·습도·1시간 강수량·풍향·풍속)
  - 시간별 예보: 단기예보 `getVilageFcst`(3일, 1시간 간격) + 앞 6시간은 초단기예보 `getUltraSrtFcst`로 보정
  - 일별 예보: 단기예보를 하루로 묶어 낮/밤 반나절, 최저·최고기온(TMN/TMX), 강수확률·강수량·바람 구성
  - 위경도 → 기상청 격자(nx, ny) 변환: Lambert Conformal Conic 투영(기상청 활용가이드 공식)
    * 검증값: 서울시청 (60, 127), 부산 (98, 76), 대전 (67, 100), 광주 서구 금호동 (58, 74)
  - 발표 시각 규칙: 초단기실황 매시 10분 / 초단기예보 매시 45분 / 단기예보 02·05·08·11·14·17·20·23시 +10분
    * 발표 직후 서버가 아직 자료를 만들지 못한 경우(빈 응답) 이전 발표 시각으로 자동 재시도
- **현재 날씨 아이콘**: 비가 오지 않을 때(PTY=0)도 초단기예보의 SKY로 맑음·구름을 채웁니다.
  예보를 요청하지 않아 시간별 예보가 비어 있는 새로고침에서도 현재 날씨 아이콘이 비지 않습니다.
- **앱 아이콘**: 포크 빌드도 정식 Breezy Weather 로고를 씁니다(기존에는 안드로이드 기본 로봇).
- **대기질 소스** (같은 "기상청 (대한민국)" 소스 안에서 지원)
  - 측정소별 실시간 `getMsrstnAcctoRltmMesureDnsty` → PM10, PM2.5, O₃, NO₂, CO, SO₂
  - 측정소를 모르면 시·도별 실시간 `getCtprvnRltmMesureDnsty`로 대체
  - 에어코리아는 SO₂·NO₂·O₃·CO를 ppm으로 주므로 µg/m³(CO는 mg/m³)로 환산해 표시
  - 가장 가까운 측정소: 「에어코리아_측정소정보」 `getMsrstnList`의 WGS84 좌표로 거리 계산
    (이 서비스를 신청하지 않았으면 시·도 목록에서 이름으로 추정)
- **API 키 설정 UI**: 설정 → 날씨 소스 맨 위, **공공데이터포털 공용 인증키 1칸**
  - 공공데이터포털은 계정당 인증키가 하나이므로, 기상청 예보와 에어코리아 대기질이 **같은 키**를 씁니다
  - **Encoding 키와 Decoding 키 모두** 동작합니다(인코딩된 키는 내부에서 한 번 디코딩해 이중 인코딩을 막습니다)
  - 키를 붙여넣을 때 섞여 들어간 **공백·줄바꿈·탭은 저장 전에 자동으로 지웁니다**(읽을 때도 한 번 더 정리)
  - 키를 넣은 뒤 `한국 위치를 기상청으로 다시 맞추기`를 누르면, 예전에 추가해 둔 대한민국 위치도
    기상청 예보 + 에어코리아 대기질로 한 번에 바뀝니다

## 준비물 (공공데이터포털 활용신청)

| 서비스 | 용도 | 필수 |
| --- | --- | --- |
| 기상청_단기예보 조회서비스 | 현재·시간별·일별 예보 | 필수 |
| 한국환경공단_에어코리아_대기오염정보 | 대기질(PM10·PM2.5·O₃·NO₂·CO·SO₂) | 대기질을 쓸 때 |
| 한국환경공단_에어코리아_측정소정보 | 가장 정확한 측정소 자동 선택 | 선택(권장) |

세 서비스 모두 무료·자동승인이고, 한 계정에서 받은 **일반 인증키 하나**를 셋 다에 쓸 수 있습니다.

## 날씨 소스 화면 (단순화)

- 이 빌드는 전 세계 수십 개 기상청 소스가 줄줄이 나오지 않습니다.
  - **설정 → 날씨 소스**: 맨 위에 `기상청 (대한민국)` 공용 인증키 한 칸, 그 아래 `기본 소스`에 `자동` / `기상청 (대한민국)`
  - 다른 나라·기타 소스는 맨 아래 `다른 나라·기타 소스`를 눌러야 펼쳐집니다
- **위치 편집 → 날씨 소스**: 대한민국 위치에서는 `기상청 (대한민국)`과 최소 폴백(`Open-Meteo`)만 보입니다
- `자동`으로 위치를 추가하면 대한민국 위치는 기상청(예보·현재·대기질)이 1순위로 잡힙니다

## 설치

- 릴리스 페이지의 APK(arm64-v8a)를 내려받아 설치합니다.
- 패키지 이름은 `org.breezyweather.debug` (디버그 서명)라서 **정식 Breezy Weather와 동시에 설치**됩니다.
  공식 앱 위에 덮어쓰이지 않으므로 안심하고 비교해 보세요.
- 정식 앱의 설정·위치는 자동으로 넘어오지 않습니다(패키지가 다름).

## 업데이트

- 디버그 빌드도 **고정 키(`ci/kma-debug.keystore`)로 서명**하므로, 다음 빌드부터는 새 APK를 기존 앱 위에 그대로 설치할 수 있습니다.
  (GitHub Actions 러너는 매번 새 디버그 키를 만들어 서명이 달라지기 때문에, 키를 저장소에 고정했습니다.)
- 2026-12-10 새벽에 배포한 첫 APK는 러너가 만든 임시 키로 서명되어 있습니다.
  **그 버전이 설치되어 있다면 딱 한 번만 앱을 삭제하고 새로 설치**해야 합니다(설정·API 키 다시 입력).
  그 다음부터는 덮어쓰기 설치가 됩니다.
- 서명 인증서 SHA-256: `10837bbc270209d39adee8a322febfe1d5001115af62e13f073bbbb4a0e7d434`

## 버전

| 버전 | 바뀐 것 |
| --- | --- |
| `6.2.3-kma3` (versionCode 60205) | 앱 아이콘을 정식 Breezy Weather 로고로 복구, API 키 공백·줄바꿈 자동 제거, 비가 오지 않을 때도 현재 날씨 아이콘 유지 |
| `6.2.3-kma2` (versionCode 60204) | 고정 서명 키로 서명(이후 덮어쓰기 설치 가능), CI가 arm64-v8a APK 하나만 올리도록 축소 |

## 빌드

GitHub Actions(`.github/workflows/build-kma.yml`)가 push·태그·수동 실행에서
`testBasicDebugUnitTest`와 `assembleBasicDebug`를 돌리고 APK를 아티팩트/릴리스에 올립니다.

로컬 빌드:

```bash
./gradlew :app:testBasicDebugUnitTest :app:assembleBasicDebug
```

> 메모리가 작은 환경(4GB 이하)에서는 `gradle.properties`의 `org.gradle.jvmargs`를 낮춰야 합니다.

## 테스트

`app/src/test/kotlin/org/breezyweather/sources/kma/`

- `KmaBaseTimeTest`: 초단기실황/초단기예보/단기예보 발표 시각 후보 계산(자정 경계 포함)
- `KmaJsonTest`: 공공데이터포털 JSON 파싱(배열·단일 객체·빈 값·오류 응답·숫자형 값)
- `KmaCurrentWeatherTest`: 인증키 공백·줄바꿈 정리, 현재 날씨 코드(실황 PTY → 시간별 예보 → 초단기예보 SKY) 결정
- `KmaGridTest`, `AirKoreaSidoTest`: 격자 변환, 시·도 판별

## 라이선스

원본과 같은 LGPL-3.0을 따릅니다(`LICENSE`). 수정한 파일은 `org.breezyweather.sources.kma` 패키지에 있습니다.
