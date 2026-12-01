# Linux windows summary

Refresh 120 Hz (display dump); an interval over 1.5x the period (12.5 ms) counts as over budget. Cells are the median over 2 round(s), min-max in brackets; n/a means the track is not in the trace.

```
build: 2.0.0-pre.1
label: baseline1
device: A065 (Android 16), 1080x2412
scenario: linux-windows.txt, phases run: idle-none,idle-static-x11,gl-x11,gl-wl,gl-x11-full,gl-wl-full,term-x11,term-wl,firefox-x11,firefox-wl,chromium-x11,chromium-wl,mixed,four-windows,gl-x11-software,desktop-xfce-idle
phase_seconds: 20 rounds: 2 settle: 8
power_save: 0
refresh_hz: 
battery_start: level level:, temp 370/10 C, AC powered: true
thermal_start: Thermal Status: 1
unknown
gpu_env: # Adreno 730: turnip-zink — a Qualcomm Adreno GPU: Turnip drives it directly and Zink puts OpenGL on top (the Vulkan loader comes with mesa);export MESA_LOADER_DRIVER_OVERRIDE=zink;export TU_DEBUG=noconform;export VK_ICD_FILENAMES=/data/data/com.termux/files/usr/share/vulkan/icd.d/freedreno_icd.aarch64.json;;
time: 2026-11-30T19:45:07Z
```

### Posting

| phase | posts/s per window (busiest first) | post interval p50 ms | p95 | p99 | over 1.5x refresh | commits/s | commits never posted | commit-to-post p50 ms | p95 | tick late p50 ms | p95 | texFrames/s | input-to-post p50 ms | p95 | client FPS | renderer |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| idle-none | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| idle-static-x11 | 59.8 | 13.1 (13.0-13.3) | 24.3 (24.0-24.6) | 26.9 (26.9-26.9) | 51% (51-52) | 59.8 (59.8-59.8) | 0% (0-0) | 10.2 (10.2-10.2) | 16.0 (15.9-16.1) | 0.1 (0.1-0.1) | 0.6 (0.3-0.8) | 46.6 (46.3-46.9) | n/a | n/a | n/a | n/a |
| gl-x11 | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)) |
| gl-wl | 83.7 | 11.2 (11.2-11.2) | 14.8 (14.1-15.4) | 23.3 (23.0-23.5) | 9% (9-9) | 241 (237-244) | 65% (65-66) | 6.6 (6.5-6.6) | 9.8 (9.7-9.8) | 0.1 (0.1-0.1) | 0.2 (0.2-0.2) | 67.2 (67.1-67.2) | n/a | n/a | 250 (246-254) | zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)) |
| gl-x11-full | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)) |
| gl-wl-full | 87.1 | 11.2 (11.2-11.2) | 13.1 (12.9-13.2) | 18.7 (15.4-22.1) | 9% (8-10) | 165 (164-165) | 47% (47-48) | 9.9 (9.9-9.9) | 11.6 (11.4-11.8) | 0.0 (0.0-0.0) | 0.2 (0.2-0.2) | 77.2 (76.6-77.8) | n/a | n/a | 169 (169-170) | zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)) |
| term-x11 | 37.9 | 22.9 (22.7-23.1) | 58.6 (43.3-73.9) | 91.9 (59.6-124) | 72% (72-73) | 37.9 (33.6-42.1) | 0% (0-0) | 3.8 (3.2-4.4) | 11.5 (11.0-11.9) | 0.1 (0.1-0.1) | 27.0 (16.8-37.3) | 35.6 (31.6-39.6) | n/a | n/a | n/a | n/a |
| term-wl | 33.0 | 23.9 (23.9-24.0) | 65.5 (54.3-76.6) | 117 (112-121) | 100% (100-100) | 33.0 (31.7-34.2) | 0% (0-0) | 5.0 (4.8-5.2) | 10.3 (9.9-10.6) | 0.1 (0.1-0.1) | 19.0 (14.4-23.6) | 32.9 (31.6-34.1) | n/a | n/a | n/a | n/a |
| firefox-x11 | 87.2 | 11.3 (11.3-11.4) | 14.3 (13.8-14.8) | 17.4 (16.5-18.3) | 15% (11-20) | 87.2 (86.6-87.9) | 0% (0-0) | 10.2 (10.2-10.2) | 13.0 (12.6-13.4) | 0.1 (0.1-0.1) | 1.0 (0.8-1.1) | 68.0 (64.4-71.6) | n/a | n/a | n/a | n/a |
| firefox-wl | 69.0 | 12.6 (11.3-14.0) | 21.8 (15.0-28.7) | 27.2 (22.9-31.5) | 43% (22-64) | n/a | n/a | 34208 (33206-35210) | 43214 (42435-43993) | 0.4 (0.1-0.7) | 3.3 (0.9-5.7) | 59.4 (49.0-69.7) | n/a | n/a | n/a | n/a |
| chromium-x11 | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| chromium-wl | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| mixed | 83.9 | 11.2 (11.2-11.2) | 13.9 (13.6-14.1) | 23.4 (23.3-23.6) | 8% (7-9) | 243 (241-244) | 65% (65-65) | 7.3 (7.3-7.3) | 9.9 (9.9-9.9) | 0.1 (0.1-0.1) | 0.2 (0.2-0.2) | 42.6 (40.5-44.6) | n/a | n/a | 250 (248-253) | zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)) |
| four-windows | 67.4 / 61.0 / 48.7 / 47.4 | 15.8 (15.7-16.0) | 30.3 (30.3-30.4) | 42.1 (37.6-46.7) | 64% (64-65) | 276 (253-299) | 27% (26-29) | 8.2 (7.3-9.0) | 19.7 (17.8-21.6) | 0.3 (0.2-0.4) | 6.3 (6.1-6.5) | 172 (148-197) | n/a | n/a | 166 (162-170) | zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)) |
| gl-x11-software | 49.0 | 11.3 (11.3-11.4) | 35.3 (35.2-35.5) | 38.4 (37.3-39.5) | 45% (45-46) | 49.0 (48.3-49.7) | 0% (0-0) | 9.8 (9.7-9.9) | 10.9 (10.8-10.9) | 0.1 (0.1-0.1) | 12.3 (12.2-12.3) | 40.9 (40.4-41.5) | n/a | n/a | 23 (23-23) | llvmpipe (LLVM 21.1.8, 128 bits) |
| desktop-xfce-idle | 0 | n/a | n/a | n/a | n/a | 0 | n/a | 3.9 | 3.9 | 0.1 | 48194 | 0 | n/a | n/a | n/a | n/a |

### Compositor cost (ms per post / ms per second of trace)

| phase | Wl.lock | Wl.copy | Wl.post | Wl.tick |
|---|---|---|---|---|
| idle-none | n/a / n/a | n/a / n/a | n/a / n/a | n/a / n/a |
| idle-static-x11 | 0.99 (0.96-1.02) / 59.4 (57.6-61.1) | 3.05 (3.03-3.07) / 182 (181-183) | 1.12 (1.10-1.14) / 66.9 (65.7-68.0) | 5.26 (5.20-5.33) / 315 (311-318) |
| gl-x11 | n/a / n/a | n/a / n/a | n/a / n/a | n/a / n/a |
| gl-wl | 0.64 (0.64-0.65) / 53.9 (53.6-54.1) | 0.99 (0.99-0.99) / 82.7 (82.6-82.9) | 0.71 (0.70-0.72) / 59.4 (58.6-60.2) | 3.82 (3.82-3.83) / 320 (318-322) |
| gl-x11-full | n/a / n/a | n/a / n/a | n/a / n/a | n/a / n/a |
| gl-wl-full | 2.03 (1.97-2.08) / 177 (173-181) | 1.69 (1.63-1.75) / 147 (142-152) | 1.31 (1.21-1.42) / 115 (106-123) | 8.75 (8.71-8.79) / 763 (763-763) |
| term-x11 | 0.70 (0.65-0.74) / 26.5 (22.0-31.1) | 1.33 (1.20-1.45) / 50.8 (40.5-61.1) | 0.76 (0.71-0.80) / 29.0 (24.0-33.9) | 2.85 (2.64-3.06) / 109 (88.8-129) |
| term-wl | 0.81 (0.80-0.82) / 26.6 (26.0-27.2) | 2.68 (2.58-2.77) / 88.3 (82.1-94.6) | 1.09 (1.09-1.10) / 36.0 (34.6-37.4) | 4.66 (4.58-4.75) / 154 (145-162) |
| firefox-x11 | 0.82 (0.72-0.92) / 71.2 (62.9-79.6) | 1.56 (1.53-1.59) / 136 (134-138) | 0.99 (0.87-1.11) / 86.4 (76.6-96.2) | 3.45 (3.19-3.71) / 301 (280-321) |
| firefox-wl | 1.23 (0.71-1.75) / 77.2 (60.0-94.4) | 7.79 (6.14-9.43) / 513 (509-516) | 1.19 (0.83-1.54) / 76.7 (70.0-83.4) | 10.30 (7.78-12.81) / 673 (654-692) |
| chromium-x11 | n/a / n/a | n/a / n/a | n/a / n/a | n/a / n/a |
| chromium-wl | n/a / n/a | n/a / n/a | n/a / n/a | n/a / n/a |
| mixed | 0.47 (0.46-0.48) / 39.5 (38.8-40.1) | 0.57 (0.53-0.61) / 47.8 (44.7-50.9) | 0.45 (0.43-0.47) / 38.0 (36.5-39.6) | 2.47 (2.34-2.60) / 207 (197-217) |
| four-windows | 0.83 (0.82-0.85) / 167 (153-181) | 0.91 (0.75-1.07) / 179 (166-192) | 0.95 (0.90-0.99) / 189 (178-200) | 3.23 (2.87-3.60) / 642 (635-649) |
| gl-x11-software | 0.52 (0.52-0.52) / 25.4 (25.1-25.6) | 0.64 (0.63-0.64) / 31.2 (30.9-31.6) | 0.56 (0.55-0.56) / 27.2 (27.2-27.3) | 1.78 (1.77-1.79) / 87.2 (86.4-87.9) |
| desktop-xfce-idle | n/a / 0.1 | n/a / 0.1 | n/a / 0.1 | n/a / 0.2 |

### CPU (ms per second of trace; total in cores)

| phase | compositor thread | rest of compositor | Xwayland | clients | launcher main | RenderThread | surfaceflinger | total cores |
|---|---|---|---|---|---|---|---|---|
| idle-none | n/a | n/a | n/a | n/a | 9.4 (8.5-10.3) | 0.4 (0.3-0.5) | 114 (110-117) | 0.12 (0.12-0.13) |
| idle-static-x11 | 302 (298-306) | 1.8 (1.2-2.3) | 45.3 (43.6-47.0) | 140 (139-141) | 158 (153-162) | 220 (219-220) | 480 (450-511) | 1.35 (1.30-1.39) |
| gl-x11 | n/a | 4.9 (4.6-5.3) | 0.2 (0.2-0.2) | n/a | 15.7 (14.5-16.8) | 3.2 (0.8-5.6) | 119 (118-121) | 0.14 (0.14-0.15) |
| gl-wl | 335 (330-339) | 2.2 (2.0-2.3) | n/a | 343 (338-349) | 200 (200-201) | 300 (296-303) | 589 (588-589) | 1.77 (1.76-1.77) |
| gl-x11-full | n/a | 5.3 (4.6-6.0) | 0.2 (0.2-0.2) | n/a | 13.5 (12.3-14.6) | 1.2 (0.8-1.5) | 112 (108-116) | 0.13 (0.13-0.13) |
| gl-wl-full | 761 (761-762) | 1.5 (1.1-1.8) | n/a | 183 (183-183) | 182 (180-184) | 262 (246-278) | 637 (626-648) | 2.03 (2.00-2.06) |
| term-x11 | 99.2 (82.0-117) | 1.9 (1.7-2.1) | 220 (185-256) | 1088 (1082-1095) | 72.6 (66.7-78.5) | 103 (89.5-117) | 367 (349-385) | 1.95 (1.86-2.05) |
| term-wl | 148 (140-156) | 65.3 (61.9-68.7) | n/a | 1107 (1105-1109) | 78.4 (76.5-80.3) | 114 (108-121) | 385 (380-390) | 1.90 (1.87-1.93) |
| firefox-x11 | 250 (242-258) | 0.3 (0.3-0.3) | 243 (238-247) | 2422 (2155-2690) | 153 (150-156) | 226 (218-235) | 524 (497-551) | 3.82 (3.58-4.05) |
| firefox-wl | 651 (621-680) | 0.5 (0.3-0.6) | n/a | 1939 (1716-2161) | 146 (124-169) | 216 (179-253) | 472 (445-498) | 3.42 (3.15-3.70) |
| chromium-x11 | n/a | 0.5 (0.5-0.5) | 14.7 (14.4-15.1) | 1661 (1657-1665) | 16.8 (16.5-17.0) | 7.3 (6.2-8.4) | 135 (134-137) | 1.84 (1.83-1.84) |
| chromium-wl | n/a | 3.1 (3.0-3.2) | 0.2 (0.2-0.2) | n/a | 14.3 (14.0-14.5) | 1.2 (1.1-1.3) | 119 (117-121) | 0.14 (0.14-0.14) |
| mixed | 222 (211-232) | 1.6 (1.6-1.6) | n/a | 278 (270-287) | 636 (629-644) | 227 (221-232) | 510 (492-528) | 1.87 (1.86-1.89) |
| four-windows | 469 (464-473) | 0.2 (0.2-0.2) | 265 (224-307) | 3562 (3502-3623) | 217 (207-227) | 247 (222-273) | 369 (345-393) | 5.13 (4.97-5.29) |
| gl-x11-software | 83.0 (82.1-84.0) | 1.8 (1.6-1.9) | 53.1 (53.0-53.3) | 954 (953-954) | 102 (100-103) | 144 (142-146) | 383 (375-391) | 1.72 (1.71-1.73) |
| desktop-xfce-idle | 0.2 | 0.7 (0.6-0.8) | 0.3 (0.1-0.5) | 33.2 (31.0-35.3) | 12.6 (8.7-16.4) | 3.8 (1.0-6.6) | 117 (113-120) | 0.17 (0.16-0.18) |

### Launcher frames and memory

| phase | frames/s | janky, any type | janky, app deadline missed | gfxinfo janky % | PSS launcher MB | PSS compositor MB |
|---|---|---|---|---|---|---|
| idle-none | 0.1 (0.1-0.1) | 0% (0-0) | 0% (0-0) | 50 (0-100) | 197 (191-202) | n/a |
| idle-static-x11 | 46.8 (46.6-47.1) | 16% (8-24) | 5% (4-5) | 6.4 (4.6-8.2) | 213 (209-217) | 32.8 (30.3-35.2) |
| gl-x11 | 0.3 (0.2-0.5) | 72% (44-100) | 67% (33-100) | 65.4 (30.8-100) | 217 (216-218) | n/a |
| gl-wl | 67.4 (67.1-67.7) | 7% (3-11) | 2% (2-2) | 4.0 (2.1-5.9) | 209 (208-211) | 25.3 (22.8-27.7) |
| gl-x11-full | 0.2 (0.2-0.3) | 78% (75-80) | 68% (60-75) | 71.7 (60-83.3) | 211 (199-222) | n/a |
| gl-wl-full | 77.4 (76.8-78.0) | 5% (1-10) | 0% (0-1) | 0.7 (0.2-1.3) | 199 (199-200) | 23.8 (22.6-24.9) |
| term-x11 | 35.9 (32.0-39.8) | 44% (43-44) | 1% (0-1) | 1.3 (0.7-1.8) | 251 (237-266) | 31.1 (30.4-31.8) |
| term-wl | 33.2 (32.0-34.4) | 29% (27-31) | 1% (1-1) | 1.7 (1.4-2.0) | 200 (169-232) | 26.1 (25.7-26.5) |
| firefox-x11 | 68.3 (64.7-71.9) | 22% (18-26) | 1% (1-1) | 2.9 (2.1-3.7) | 242 (241-242) | 31.3 (31.0-31.5) |
| firefox-wl | 59.7 (49.3-70.0) | 30% (23-37) | 5% (1-9) | 9.3 (2.3-16.3) | 234 (232-236) | 26.7 (26.5-26.9) |
| chromium-x11 | 0.6 (0.6-0.6) | 91% (82-100) | 73% (55-91) | 63.3 (53.3-73.3) | 193 (167-218) | 25.6 (25.3-25.8) |
| chromium-wl | 0.2 (0.2-0.2) | 100% (100-100) | 88% (75-100) | 90 (80-100) | 196 (195-197) | n/a |
| mixed | 50.9 (47.1-54.8) | 90% (89-91) | 60% (49-72) | 43.0 (35.0-51.0) | 202 (170-233) | 23.8 (23.7-23.9) |
| four-windows | 48.8 (46.8-50.8) | 66% (55-77) | 4% (2-6) | 12.5 (8.1-16.9) | 199 (186-211) | 36.1 (36.1-36.2) |
| gl-x11-software | 41.2 (40.8-41.6) | 7% (7-8) | 1% (1-1) | 1.9 (1.7-2.0) | 191 (190-192) | 25.3 (25.0-25.7) |
| desktop-xfce-idle | 0.3 (0.1-0.5) | 94% (89-100) | 89% (78-100) | 75 (50-100) | 188 (186-189) | 25.6 (25.5-25.6) |

### x11 against its wl twin (wl minus x11)

| pair | total CPU cores | post interval p95 ms | over-budget share |
|---|---|---|---|
| gl-x11 / gl-wl | +1.63 | n/a | n/a |
| gl-x11-full / gl-wl-full | +1.89 | n/a | n/a |
| term-x11 / term-wl | -0.05 | +6.9 | +0.27 |
| firefox-x11 / firefox-wl | -0.39 | +7.5 | +0.28 |
| chromium-x11 / chromium-wl | -1.70 | n/a | n/a |

### Each phase against idle-none (phase minus idle-none)

| phase | total CPU cores | launcher main ms/s | PSS launcher MB | PSS compositor MB | janky share (any) |
|---|---|---|---|---|---|
| idle-static-x11 | +1.22 | +148 | +16.5 | n/a | +0.16 |
| gl-x11 | +0.02 | +6.3 | +20.2 | n/a | +0.72 |
| gl-wl | +1.65 | +191 | +12.8 | n/a | +0.07 |
| gl-x11-full | +0.01 | +4.1 | +14.0 | n/a | +0.78 |
| gl-wl-full | +1.90 | +173 | +2.9 | n/a | +0.05 |
| term-x11 | +1.83 | +63.3 | +54.7 | n/a | +0.44 |
| term-wl | +1.77 | +69.0 | +3.9 | n/a | +0.29 |
| firefox-x11 | +3.69 | +143 | +45.0 | n/a | +0.22 |
| firefox-wl | +3.30 | +137 | +37.6 | n/a | +0.30 |
| chromium-x11 | +1.71 | +7.4 | -3.6 | n/a | +0.91 |
| chromium-wl | +0.01 | +4.9 | -0.4 | n/a | +1 |
| mixed | +1.75 | +627 | +5.3 | n/a | +0.90 |
| four-windows | +5.01 | +208 | +2.1 | n/a | +0.66 |
| gl-x11-software | +1.60 | +92.4 | -6.0 | n/a | +0.07 |
| desktop-xfce-idle | +0.04 | +3.2 | -8.8 | n/a | +0.94 |

### Clients opened per phase

- idle-none: none
- idle-static-x11: widget-factory (x11, gpu)
- gl-x11: gl (x11, gpu, DEAD, zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)))
- gl-wl: gl (wl, gpu, zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)))
- gl-x11-full: gl (x11, gpu, DEAD, zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)))
- gl-wl-full: gl (wl, gpu, zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)))
- term-x11: term (x11, gpu)
- term-wl: term (wl, gpu)
- firefox-x11: firefox (x11, gpu)
- firefox-wl: firefox (wl, gpu)
- chromium-x11: chromium (x11, gpu)
- chromium-wl: chromium (wl, gpu, DEAD)
- mixed: gl (wl, gpu, zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP)))
- four-windows: gl (wl, gpu, zink Vulkan 1.4(Turnip Adreno (TM) 725 (MESA_TURNIP))), term (x11, gpu), firefox (x11, gpu), widget-factory (x11, gpu)
- gl-x11-software: gl (x11, software, llvmpipe (LLVM 21.1.8, 128 bits))
- desktop-xfce-idle: session:xfce (session)
