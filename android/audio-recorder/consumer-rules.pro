# 録音モジュールは難読化の対象外（ネイティブとの JNI 名を保つ）
-keep class com.dendentel.audiorec.RnnoiseProcessor { *; }
