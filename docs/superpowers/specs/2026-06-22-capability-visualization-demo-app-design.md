# 三端能力可视化 Demo App + 端到端 UI 测试 — 设计

Status: approved (design) · 2026-06-22
Scope: 设计文档(本 spec)。三套原生 app 与 flow 的实现拆为后续独立子项目,本轮**不写代码**。

## 1. 目标与动机

为 Maestro 的每个**交互类能力**提供一个**看得见**的真机演示 + 端到端 UI 测试:三端(Android / iOS / HarmonyOS)各有一个原生 demo app,同一个能力在三端有**一致的操作面与可视结果**(如 tap 显示点击次数、滑动在画布上画出带颜色的轨迹、下拉刷新长列表),从而:

1. 直观看到"具体操作了什么 + 看得见的结果";
2. 三端**横向对比**同一能力的真实表现(含输入语义/输出数据的端差异);
3. 在现有**单元测试(FakeDriver,验证几何/编排)**之上,补一层**端到端 UI 测试**(验证真机上能力的真实可视效果)。互补,不重叠。

## 2. 范围

**纳入**:所有"看得见效果"的**交互类能力**(触控/手势/输入/滚动/导航/方向/断言目标),以及**非可视能力的状态面板降级展示**(定位/权限/飞行/代理/剪贴板/变量等用文字回显)。

**排除(YAGNI)**:纯 host 层流程控制(repeat/retry/runFlow/runScript/evalScript/defineVariables)不做专屏——它们在 **flow 层**演示(例:`repeat` 驱动 tap N 次 → 计数屏显示 N),通过对其它能力屏的**效果**体现。

## 3. 架构(三端 UX 一致,各自原生实现)

技术栈(用户指定):**Android = View(非 Compose)· iOS = Swift(UIKit)· HarmonyOS = ArkTS**。三端**同一套 UX 规格、同一套元素标识、同一套 flow**。

```
首页 Home(分类长列表,本身也是 scroll/pullToRefresh 测试面)
  ├─ 触控    → Tap / DoubleTap / LongPress 屏
  ├─ 手势    → Swipe / Scroll / ScrollUntilVisible / Pinch / DragAndDrop /
  │            PullToRefresh / SwipeRowAction / EdgeSwipe 屏
  ├─ 输入    → InputText / EraseText / RandomInput / Clipboard / HideKeyboard 屏
  ├─ 导航键  → PressKey / Back / AppLifecycle / OpenLink 屏
  ├─ 断言    → AssertVisible(显隐切换)/ Wait(延迟出现)屏
  ├─ 采集    → Screenshot / Recording 屏
  └─ 设备    → Orientation / Location / Permissions / AirplaneMode / Proxy 状态面板
```

**每个详情屏统一三段式**:
- **操作区(target)**:被操作的目标(按钮/画布/输入框/列表/可拖块…)
- **可视化区(viz)**:计数器 / 带颜色轨迹画布 / 刷新动画 / 文本回显 / 状态面板
- **可断言结果(result)**:固定 id 的文本 label(如 `Tapped: 3`),供 Maestro `assertVisible` 取证
- 顶部:标题 + **Reset**(复位计数/画布/状态)

**设计单元边界**:每个能力屏是一个独立、自包含的组件(单一职责、对外只暴露 id/文本契约),可独立理解与测试;首页只负责导航。

## 4. 元素标识约定(让一套 flow 跨三端复用 + 可对比)

每个可交互元素与结果文本都带**跨端一致的稳定标识**,命名规范:

```
<capabilityKey>__<role>      例:tap__button、tap__count、swipe__canvas、
                                  pinch__scale、drag__source、drag__target、
                                  pull__list、pull__count、result__text
```

| 平台 | 标识落地方式 | Maestro 选择器命中 |
|---|---|---|
| Android | `android:id`(resourceName = `<name>`)+ 同名 `contentDescription` | `id:` 匹配 resource-id |
| iOS | `accessibilityIdentifier = <name>` | `id:` 匹配 accessibilityIdentifier |
| HarmonyOS | ArkUI `.id("<name>")` | `id:` 匹配组件 id |

文本标签三端统一(中英一致),`tapOn:{text}` 与 `tapOn:{id}` 在三端 driver 都能命中 → **同一套 YAML flow 三端复用**。

> 约束:id 命名为各端合法标识(字母/数字/下划线),避免平台保留字符。

## 5. 能力 → 可视化 → 可断言结果 → Maestro 命令(完整表)

图例:三端支持沿用能力矩阵(Harmony 缺口项见 §7)。

### 触控
| 能力 | 操作区 | 可视化 / 可断言结果 | 触发命令 |
|---|---|---|---|
| tap | `tap__button` 按钮 | 涟漪 + `tap__count` 文本 `Tapped: N` | `tapOn:{id:tap__button}` |
| doubleTap | `dtap__area` 区域 | `dtap__count` `Double-tapped: N` | `doubleTapOn` |
| longPress | `lp__area` 区域 | 按压进度环 + `lp__result` `Long-pressed (Nms)` | `longPressOn` |

### 手势
| 能力 | 操作区 | 可视化 / 可断言结果 | 触发命令 |
|---|---|---|---|
| swipe(方向/两点) | `swipe__canvas` 画布 | 画带箭头轨迹线,**方向→颜色**(上绿/下蓝/左橙/右紫);`swipe__result` `Swipe: UP` | `swipe` |
| scroll | `scroll__list` 100+ 项列表 | `scroll__top` 显示当前可见首项 index | `scroll` |
| scrollUntilVisible | `suv__list` 长列表(目标项 `suv__target`) | 滚到目标项高亮 + `suv__result` `Reached target` | `scrollUntilVisible` |
| pinch | `pinch__box` 可缩放方块 | 两指轨迹两条线(放大绿/缩小红)+ `pinch__scale` `Scale: 1.8x` | `pinch` |
| dragAndDrop | `drag__source` 可拖块 + `drag__target` 投放区 | 拖入后目标变色 + `drag__result` `Dropped` | `dragAndDrop` |
| pullToRefresh | `pull__list` 长列表 | 下拉 spinner + 插入新行 + `pull__count` `Refreshed: N` | `pullToRefresh` |
| swipeRowAction | `row__item` 列表行 | 左滑露出删除/置顶 + `row__result` `Action revealed` | `swipeRowAction` |
| edgeSwipe | `edge__canvas` 全屏画布 | 从边缘起点画轨迹 + `edge__result` `Edge: LEFT` | `edgeSwipe` |

### 输入
| 能力 | 操作区 | 可视化 / 可断言结果 | 触发命令 |
|---|---|---|---|
| inputText | `input__field` 输入框 | 回显 `input__echo` `You typed: …` + 字数 | `inputText` |
| eraseText | `input__field` | `input__echo` 显示删除后的值 | `eraseText` |
| inputRandom* | `input__field` | 回显随机内容(类型标注) | `inputRandom*` |
| clipboard(copy/set/paste) | `clip__source` / `clip__field` | `clip__echo` 显示粘贴内容 | `copyTextFrom`/`setClipboard`/`pasteText` |
| hideKeyboard | `input__field` | `kb__state` `Keyboard: hidden` | `hideKeyboard` |

### 导航 / 按键
| 能力 | 操作区 | 可视化 / 可断言结果 | 触发命令 |
|---|---|---|---|
| pressKey | — | `key__last` 显示最近按键 | `pressKey` |
| back | 进入二级页 | `nav__depth` 返回后栈深变化 | `back` |
| AppLifecycle(launch/stop/kill/clearState) | 一个持久计数 `life__counter` | clearState 后归零,验证状态清除 | `launchApp(clearState)` 等 |
| openLink / openBrowser | `link__button` | 进入应用内 deep-link 落地页 `link__landing` | `openLink` |

### 断言 / 等待
| 能力 | 操作区 | 可视化 / 可断言结果 | 触发命令 |
|---|---|---|---|
| assertVisible / assertNotVisible | `vis__toggle` 显隐开关 | `vis__target` 元素显隐 | `assertVisible`/`assertNotVisible` |
| extendedWaitUntil / waitForAnimationToEnd | `wait__start` 按钮 | 延迟 N 秒后出现 `wait__done`;动画结束标志 | `extendedWaitUntil` |
| assertWithAI / assertScreenshot / extractTextWithAI | 任意屏 | 截图取证(需配置 AI 服务) | 对应命令 |

### 采集
| 能力 | 操作区 | 可视化 / 可断言结果 | 触发命令 |
|---|---|---|---|
| takeScreenshot / startRecording / stopRecording | 任意屏 | 产物落盘(无需专屏) | 对应命令 |

### 设备 / 系统(状态面板,多为 Android/iOS)
| 能力 | 状态面板回显 | 触发命令 | 三端 |
|---|---|---|---|
| setOrientation | `orient__state` portrait/landscape + 角度(**可视:界面随方向变化**) | `setOrientation` | 三端 |
| setLocation / travel | `loc__state` 当前模拟经纬度 | `setLocation`/`travel` | A/iOS |
| setPermissions | `perm__state` 权限态 | `setPermissions` | A/iOS |
| addMedia | `media__count` 相册数量 | `addMedia` | A/iOS |
| setAirplaneMode / toggleAirplaneMode | `air__state` 开/关 | `setAirplaneMode` | A/iOS |
| setProxy / resetProxy | `proxy__state` 当前代理 | (原语) | A/iOS |

## 6. 测试契约(端到端 UI flows)

- **每能力一个 flow**:`launchApp` → 进入对应屏 → 执行命令 → `assertVisible` 可视结果(如 `assertVisible: "Tapped: 3"`)。
- **轨迹类**(swipe/pinch/edgeSwipe):路径难以纯文本断言 → 断言"操作已发生"的状态文本(如 `Swipe: UP`)+ flow 末尾 `takeScreenshot`,产出**三端可视对比图**。
- **目录**:`maestro-demo/flows/<capabilityKey>.yaml`(对齐 id,跨端共享);三端差异处用 `runFlow` + 条件或单独 `flows/<platform>/` 覆盖。
- **取证**:每个 flow 结尾 `takeScreenshot`,统一命名,便于三端对照归档。

## 7. 三端支持差异处理

沿用能力矩阵(§ 之前分析):Harmony 平台层不支持 `pinch`(多指)、`setLocation`/`travel`、`setPermissions`、`addMedia`、`setAirplaneMode`/`toggleAirplaneMode`、`setProxy`。

- 这些屏在 **Harmony app** 中仍存在,但显示"**本平台不支持**(平台层限制)",对应 flow 在 Harmony 上断言该提示(而非功能结果),做到**优雅降级**而非缺屏。
- 其余能力三端 flow 一致。

## 8. 拆解为子项目(各自 spec→plan→实现)

1. **本 spec**:共享设计 + 元素标识约定 + 能力可视化全表(已完成)。
2. **子项目 A — Android(View)参考实现 + 全量 flow** → 在华为真机验证(当前唯一能真机跑 maestro 的端)。作为三端基准。
3. **子项目 B — iOS(Swift/UIKit)** → 模拟器验证(真机受签名/iOS26 限制)。
4. **子项目 C — HarmonyOS(ArkTS)** → daemon 修复后验证。

每个子项目独立 `writing-plans` → 实现 → `finishing-a-development-branch`。

## 9. 验证现实(已知约束)

- **Android 真机**:可完整跑 maestro flow(本工程主要验证面)。
- **iOS 模拟器**:原生 Swift app 构建到模拟器,可跑 flow。**iOS 真机**:maestro runner 通信在 iOS 26/CoreDevice 受限(本仓库既有问题),flow 可写不可实跑。
- **HarmonyOS**:hypium daemon 在 NEXT 设备上当前不服务,maestro 无法驱动;app 可构建运行,flow 待 daemon 修复后验证。

## 10. 与现有单测的关系

- 单测(`maestro-test` FakeDriver + `GestureGeometryTest` 等):验证 host 几何/编排,无设备。
- 本工程:**端到端 UI 测试**,验证真机上能力的真实可视效果与三端差异。两者互补。

## 11. 风险与排除项

- **风险 — 工作量**:三套原生 app 体量大,故按端分期,Android 先行且独立可交付。
- **风险 — 验证受限**:iOS 真机 / Harmony daemon 受环境限制(§9),不阻塞 app 与 flow 的产出。
- **排除**:纯 host 流程控制专屏;Harmony 平台不支持能力的"真实现"(只做降级提示);AI 类能力的离线断言(需外部服务)。

## 12. 验收标准(本 spec 的"完成"=)

1. 能力可视化全表覆盖能力矩阵中**全部交互类能力**,每项有:操作区 + 可视化 + 可断言结果 + 元素 id + 触发命令。
2. 元素标识约定在三端可落地(给出每端映射方式)。
3. 测试契约(flow 结构、断言方式、取证)明确。
4. 拆解为可独立实施的子项目 + 分期顺序。
5. 三端差异(Harmony 缺口)有明确降级方案。
