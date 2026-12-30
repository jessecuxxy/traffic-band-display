#!/usr/bin/env bash
# 用 adb 模拟高德车机版的 60073 广播，验证手机端接收与手环转发链路。
# 前提：手机已安装并启动「车用红绿灯」，手环端已打开并在等待。
# 只发给 com.trafficband.light，避免影响真正的高德车机版。
set -euo pipefail

ADB="${ADB:-adb}"

send_nav() {
  local status="$1" dir="$2" seconds="$3" label="$4"
  echo "→ 导航：$label（status=$status dir=$dir ${seconds}s）"
  "$ADB" shell am broadcast \
    -a AUTONAVI_STANDARD_BROADCAST_SEND \
    -p com.trafficband.light \
    --ei KEY_TYPE 60073 \
    --ei trafficLightStatus "$status" \
    --ei dir "$dir" \
    --ei redLightCountDownSeconds "$seconds" >/dev/null
}

send_nav 1 2 25 "红灯 25 秒 直行"
sleep 4
send_nav 4 2 12 "绿灯 12 秒 直行"
sleep 5
send_nav -1 2 4 "黄灯 4 秒 直行"
sleep 6

echo "→ 巡航 lightsData：直行绿灯 15 秒"
"$ADB" shell "am broadcast -a AUTONAVI_STANDARD_BROADCAST_SEND -p com.trafficband.light --ei KEY_TYPE 60073 --es lightsData '[{\"status\":0,\"countdown\":18,\"dir\":1},{\"status\":1,\"countdown\":15,\"dir\":2},{\"status\":0,\"countdown\":25,\"dir\":3}]'" >/dev/null

echo "完成。最后应显示绿灯 15 秒 / 直行（约 9 秒后自动过期）。"
