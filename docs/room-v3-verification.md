# Room v3 업데이트 검증

실사용 기록이 없는 전용 에뮬레이터에서 실행한다. devDebug와 prod가 같은 패키지 이름을 사용하므로 대상 기기와 서명 키를 먼저 확인한다.

## APK 업데이트

1. v2 기준 커밋 `aa38635`에서 `./gradlew assembleDevDebug`로 만든 APK를 별도로 보관한다.
2. v2를 설치하고 이미지와 경로가 포함된 테스트 운동을 저장한다. `running_db`를 비교용으로 복사할 때는 앱을 종료한 뒤 WAL 파일도 함께 복사한다.
3. v3에서 `./gradlew --max-workers=1 assembleDevDebug assembleDevDebugAndroidTest`를 실행한다. 기기의 앱을 삭제하거나 데이터를 지우지 않고 아래 명령으로 업데이트한다. `ANDROID_SERIAL`에는 테스트 기기 번호를 지정한다.

```sh
adb -s "$ANDROID_SERIAL" install -r -t app/build/outputs/apk/dev/debug/app-dev-debug.apk
adb -s "$ANDROID_SERIAL" install -r -t app/build/outputs/apk/androidTest/dev/debug/app-dev-debug-androidTest.apk
runner=com.devhjs.runningtracker.test/androidx.test.runner.AndroidJUnitRunner
adb -s "$ANDROID_SERIAL" shell am instrument -w "$runner"
```

`installedApplicationOpensV3Database`가 앱의 Hilt 설정으로 실제 DB를 열고 무결성을 검사한다. 업데이트 전후 `running_table`의 모든 기존 열을 id 순으로 비교하고, `run_path`의 runId와 encodedPath가 일치하는지 확인한다. 기존 행의 sessionId는 모두 NULL이어야 한다.

## DB 커밋 직후 프로세스 강제 종료

일반 테스트에서는 전용 DB를 닫고 다시 연다. 실제 프로세스 종료도 검증하려면 아래 두 터미널에 같은 테스트 기기 번호를 지정한다. 이 테스트는 별도 DB와 캐시 디렉터리를 사용한다.

첫 터미널에서 아래 명령을 실행하면 DB 저장이 끝난 뒤 임시 파일을 지우기 전에 최대 60초간 대기한다.

```sh
testcase='com.devhjs.runningtracker.data.local.RunSessionPersistenceTest#committedSessionDoesNotResumeOrDuplicateAfterRestart'
adb -s "$ANDROID_SERIAL" shell am instrument -w -e class "$testcase" -e checkpointTest hold "$runner"
```

두 번째 터미널에서 커밋 표시가 확인될 때만 앱을 종료한다. 첫 터미널의 실행이 중단되는 것은 의도한 동작이다.

```sh
adb -s "$ANDROID_SERIAL" shell run-as com.devhjs.runningtracker cat cache/session-restart-test/committed &&
  adb -s "$ANDROID_SERIAL" shell am force-stop com.devhjs.runningtracker
```

첫 터미널에서 아래 명령을 실행한다. 복구 시 임시 파일이 정리되고 같은 세션을 재저장해도 최초 기록의 ID, 운동 시간 및 경로가 보존되면 통과한다.

```sh
adb -s "$ANDROID_SERIAL" shell am instrument -w -e class "$testcase" -e checkpointTest recover "$runner"
```
