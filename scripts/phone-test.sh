#!/usr/bin/env bash
# Has an app of its own ask Tritomite on a phone or emulator, with real engines and models. Takes the folder that keeps the
# models between runs, and wants both APKs built:
#   ./gradlew :app:assembleRelease :phone:assembleAndroidTest -PidSuffix=.test -PdebugSigned
set -euo pipefail
cd "$(dirname "$0")/.."
models="${1:-build/phone-test}"
mkdir -p "$models" && models="$(cd "$models" && pwd)"
there=/data/local/tmp/tritomite
sherpa=https://github.com/k2-fsa/sherpa-onnx/releases/download

# part, address, files
part() {
  local to="$models/$1" url="$2"; shift 2
  [ -d "$to" ] && return
  rm -rf "$to.new" && mkdir -p "$to.new"
  curl -fsSL --retry 3 "$url" -o "$to.new/packed"
  case "$url" in
    *.tar.bz2) mkdir "$to.new/all" && tar xjf "$to.new/packed" -C "$to.new/all"
      for f in "$@"; do find "$to.new/all" -name "$f" -exec mv {} "$to.new/$(basename "$f")" \; ; done
      rm -r "$to.new/all" "$to.new/packed" ;;
    *) mv "$to.new/packed" "$to.new/$1" ;;
  esac
  mv "$to.new" "$to"
}
part speech $sherpa/asr-models/sherpa-onnx-nemo-parakeet_tdt_ctc_110m-en-36000-int8.tar.bz2 model.int8.onnx tokens.txt 0.wav
part voices $sherpa/source-separation-models/sherpa-onnx-spleeter-2stems-int8.tar.bz2 vocals.int8.onnx accompaniment.int8.onnx
part pauses $sherpa/speaker-segmentation-models/sherpa-onnx-pyannote-segmentation-3-0.tar.bz2 model.int8.onnx
part who $sherpa/speaker-recongition-models/3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx model.onnx
part sounds $sherpa/audio-tagging-models/sherpa-onnx-ced-tiny-audio-tagging-2024-04-19.tar.bz2 model.int8.onnx class_labels_indices.csv
# A tiny model that writes nonsense, from the tests of LiteRT-LM.
part own_text https://raw.githubusercontent.com/google-ai-edge/LiteRT-LM/main/runtime/testdata/test_lm.litertlm tiny.litertlm

abi="$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
adb install -r -t "app/build/outputs/apk/release/app-$abi-release.apk"
adb install -r -t phone/build/outputs/apk/androidTest/debug/phone-debug-androidTest.apk
adb shell rm -rf $there
adb push "$models" $there
adb shell "cp $there/speech/0.wav $there/speech.wav; chmod -R a+rX $there"
adb logcat -c
out="$(adb shell am instrument -w ${TESTS:+-e class $TESTS} com.l0gic0l.tritomite.phone.test/androidx.test.runner.AndroidJUnitRunner)"
echo "$out"
adb logcat -d -s PhoneTest:V Tritomite:V AndroidRuntime:E | grep -v '^-' || true
grep -q '^OK (' <<<"$out"
