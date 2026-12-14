**Relics: Fixed Wheel** is a lightweight client-side addon for **Relics** that replaces the default active ability interface with a clean, static radial wheel centered on your screen—and locks your camera while the wheel is open.

### Features
- **Camera Lock While Wheel Is Open**: Holding the Relics active abilities key completely stops mouse movement from turning your character's camera, preventing sudden view spinning during combat and eliminating flick-back when released.
- **Fixed Circular Layout**: All unlocked active relic abilities (and synergies where supported) are arranged evenly clockwise around the screen center starting from 12 o'clock—no spinning animation and no forced pagination, making it easy to build muscle memory.
- **Adaptive Radius & Card Scaling**: Automatically adjusts wheel radius and card scale when many active abilities are equipped so icons stay clear and never overlap.
- **Smooth Selection & Full Ability Support**:
  - Move your mouse out of the center deadzone to highlight the corresponding sector immediately, or use the mouse scroll wheel to step through sectors.
  - Supports left-click activation and hold-to-cast / cyclical / interruptible / toggleable abilities natively.
  - Reuses Relics' native ability cards, cooldown overlays, status indicators, and cast sounds over a translucent radial ring backdrop.
- **Client Configuration**: Customize `enabled`, `castOnRelease` (optionally trigger the highlighted ability upon releasing the wheel key), `showRingBackdrop`, `cursorSensitivity`, `deadzoneRadius`, and `radiusScale`.

Source code: https://github.com/hp3081925122/RelicsFixedWheel

---

**Relics: Fixed Wheel（遗物固定轮盘）** 是一款面向 **Relics（遗物）** 的轻量纯客户端附属模组，将原版主动技能操作界面替换为以屏幕中心固定排布的圆盘菜单，并在呼出轮盘期间彻底锁定角色视角。

### 主要特性
- **呼出轮盘时锁定视角**：按住 Relics 主动技能热键期间，鼠标移动仅用于移动圆盘指针，角色视角完全不会随鼠标晃动，松开轮盘键也不会产生残留甩镜。
- **固定圆盘中心排布**：所有已解锁的主动遗物技能（及支持的共鸣）从正上方 12 点钟方向顺时针均匀固定围成圆盘——不旋转、不翻页，方便形成肌肉记忆。
- **自适应半径与防重叠微缩**：同时佩戴大量主动遗物时自动扩展圆盘半径并平滑微调卡片比例，保持同屏清晰易选。
- **顺手交互与全技能类型兼容**：
  - 鼠标移出中心死区即可按极角高亮选中对应扇区，同时支持鼠标滚轮顺/逆时针切换扇区。
  - 原生兼容瞬发、长按持续、可中断与开关类全部主动技能，完整保留 Relics 原生卡片样式、冷却遮罩、状态图标与施法音效，并叠加半透明圆盘底环与高亮扇区指示。
- **客户端配置项**：支持自由配置总开关 `enabled`、松开轮盘键自动施法 `castOnRelease`、圆盘底环开关 `showRingBackdrop`、指针灵敏度 `cursorSensitivity`、中心死区半径 `deadzoneRadius` 与圆盘半径倍率 `radiusScale`。

源码仓库：https://github.com/hp3081925122/RelicsFixedWheel
