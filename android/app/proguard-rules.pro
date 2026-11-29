# dendentel ProGuard/R8 rules (G1: minify 無効。将来の release 用の雛形)
# Room 生成コードは Room 側の consumer rules で保持される。
# Compose は AGP 既定ルールで対応。
-keepattributes *Annotation*
