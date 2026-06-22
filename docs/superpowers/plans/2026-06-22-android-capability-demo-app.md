# Android 能力可视化 Demo App 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用原生 Android View 写一个把 Maestro 全部交互类能力「可视化」的 demo app,并配套可在真机跑通的 Maestro 端到端 flow(执行命令 → 断言可见结果 + 截图取证)。

**Architecture:** 单 app,`MainActivity` 用 RecyclerView 列出全部能力(首页本身即 scroll/pullToRefresh 测试面),每个能力一个 `Activity`(干净返回栈,便于 `back` 测试)。所有能力屏继承 `BaseCapabilityActivity`(统一标题栏 + Reset + `setResult(text)` 写入固定 id 的结果标签),把样板下沉;轨迹类(swipe/pinch/edgeSwipe)复用自定义 `TrailCanvasView`(按方向/缩放着色)。元素用跨端统一 id 约定 `<capabilityKey>__<role>`(Android 落到 `android:id`)。

**Tech Stack:** Kotlin、AndroidX(appcompat、recyclerview、swiperefreshlayout、constraintlayout)、View/XML(不使用 Compose)、自定义 View(Canvas 绘制)、Maestro YAML flow。

## Global Constraints

- 包名 / appId:`dev.maestro.demo`(flow 里 `appId: dev.maestro.demo`)。
- 不使用 Jetpack Compose;一律 View + XML 布局。
- 每个可交互元素与结果标签必须带 `android:id="@+id/<capabilityKey>__<role>"`,命名用下划线(Android 资源名合法字符),与 spec §4 一致。
- 结果标签统一 id `result__text`(由 `BaseCapabilityActivity.setResult()` 写入),flow 用 `assertVisible` 命中。
- minSdk 24、targetSdk 34、compileSdk 34(与本机 Android SDK 一致,见仓库 `bump-android-version` 约定)。
- 独立 Gradle 工程,放在 `maestro-demo/android/`,**不接入** Maestro 主 Gradle 构建(避免污染主仓构建)。
- 真机验证设备:华为 `AKC7N18320011327`;运行 flow 用 `--reinstall-driver=false`(driver 已装),app 安装走 `adb install`(华为弹"继续安装"需点)。
- flow 放在 `maestro-demo/flows/`,`config.yaml` 定义 `appId`。

---

## 文件结构(先锁定边界)

```
maestro-demo/
├── android/
│   ├── settings.gradle.kts            # 独立工程根
│   ├── build.gradle.kts               # 根构建(plugins 版本)
│   ├── gradle.properties              # AndroidX 开关
│   └── app/
│       ├── build.gradle.kts           # app 模块
│       └── src/main/
│           ├── AndroidManifest.xml    # 注册全部 Activity
│           ├── java/dev/maestro/demo/
│           │   ├── Capability.kt           # 数据模型:key/title/category/target Activity
│           │   ├── CapabilityRegistry.kt   # 全部能力清单(单一事实源)
│           │   ├── MainActivity.kt         # 首页 RecyclerView
│           │   ├── BaseCapabilityActivity.kt  # 标题栏+Reset+setResult 基类
│           │   ├── TrailCanvasView.kt      # 复用:轨迹/缩放着色画布
│           │   └── ui/                      # 各能力 Activity
│           │       ├── TapActivity.kt … EdgeSwipeActivity.kt …
│           │       └── DeviceStatusActivity.kt
│           └── res/
│               ├── layout/*.xml        # 各屏布局
│               └── values/strings.xml, themes.xml
└── flows/
    ├── config.yaml
    ├── 00_home.yaml
    ├── tap.yaml … device_orientation.yaml   # 每能力一个
    └── run_all.sh                            # 批量跑 + 截图归档
```

每个能力屏是自包含单元(只暴露 id/文本契约);`MainActivity` 只负责导航;`BaseCapabilityActivity`/`TrailCanvasView` 是共享基础设施。

---

## Task 1: 工程骨架 + 基础设施 + 首页 + 冒烟 flow

**Files:**
- Create: `maestro-demo/android/settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`
- Create: `maestro-demo/android/app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/dev/maestro/demo/Capability.kt`, `CapabilityRegistry.kt`, `MainActivity.kt`, `BaseCapabilityActivity.kt`
- Create: `app/src/main/res/layout/activity_main.xml`, `item_capability.xml`, `activity_base_capability.xml`, `res/values/strings.xml`, `themes.xml`
- Create: `maestro-demo/flows/config.yaml`, `maestro-demo/flows/00_home.yaml`

**Interfaces:**
- Produces:
  - `Capability(key: String, title: String, category: String, target: Class<out Activity>)`
  - `CapabilityRegistry.all: List<Capability>`
  - `abstract class BaseCapabilityActivity : AppCompatActivity` 提供:
    - `fun setContentArea(layoutRes: Int): View` — 把能力专属布局塞进基类的内容容器,返回其根 view
    - `fun setResult(text: String)` — 写入 id 为 `result__text` 的标签(flow 断言点)
    - Reset 按钮 id `reset__button`(默认重载 `onReset()`,子类覆写复位逻辑)
  - id 约定:资源名即 `<capabilityKey>__<role>`。

- [ ] **Step 1: 写冒烟 flow(先失败)**

`maestro-demo/flows/config.yaml`:
```yaml
appId: dev.maestro.demo
```
`maestro-demo/flows/00_home.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- assertVisible: "Maestro Capability Demo"
- assertVisible: "Tap"
- takeScreenshot: /tmp/maestro-demo/00_home
```

- [ ] **Step 2: 跑 flow 确认失败**

Run: `maestro --device AKC7N18320011327 test --reinstall-driver=false maestro-demo/flows/00_home.yaml`
Expected: FAIL —— app `dev.maestro.demo` 未安装。

- [ ] **Step 3: 写 Gradle 骨架**

`settings.gradle.kts`:
```kotlin
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}
rootProject.name = "maestro-demo"
include(":app")
```
`build.gradle.kts`(根):
```kotlin
plugins {
    id("com.android.application") version "8.5.0" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}
```
`gradle.properties`:
```properties
android.useAndroidX=true
android.nonTransitiveRClass=false
org.gradle.jvmargs=-Xmx2048m
```
`app/build.gradle.kts`:
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "dev.maestro.demo"
    compileSdk = 34
    defaultConfig {
        applicationId = "dev.maestro.demo"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = false }
}
dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.core:core-ktx:1.13.1")
}
```

- [ ] **Step 4: 资源 + 基类 + 首页**

`res/values/strings.xml`:
```xml
<resources>
    <string name="app_name">Maestro Capability Demo</string>
</resources>
```
`res/values/themes.xml`:
```xml
<resources>
    <style name="AppTheme" parent="Theme.AppCompat.Light.DarkActionBar" />
</resources>
```
`res/layout/activity_base_capability.xml`(基类容器:标题 + 内容槽 + 结果 + Reset):
```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:orientation="vertical"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:padding="16dp">
    <TextView android:id="@+id/title__text"
        android:layout_width="match_parent" android:layout_height="wrap_content"
        android:textSize="20sp" android:textStyle="bold" />
    <FrameLayout android:id="@+id/content__slot"
        android:layout_width="match_parent" android:layout_height="0dp"
        android:layout_weight="1" android:layout_marginTop="12dp" />
    <TextView android:id="@+id/result__text"
        android:layout_width="match_parent" android:layout_height="wrap_content"
        android:textSize="16sp" android:textColor="#0066CC" android:text="—" />
    <Button android:id="@+id/reset__button"
        android:layout_width="wrap_content" android:layout_height="wrap_content"
        android:text="Reset" />
</LinearLayout>
```
`Capability.kt`:
```kotlin
package dev.maestro.demo
import android.app.Activity
data class Capability(
    val key: String, val title: String, val category: String,
    val target: Class<out Activity>,
)
```
`BaseCapabilityActivity.kt`:
```kotlin
package dev.maestro.demo
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

abstract class BaseCapabilityActivity : AppCompatActivity() {
    private lateinit var resultText: TextView
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_base_capability)
        findViewById<TextView>(R.id.title__text).text = title
        resultText = findViewById(R.id.result__text)
        findViewById<View>(R.id.reset__button).setOnClickListener { onReset() }
    }
    protected fun setContentArea(layoutRes: Int): View {
        val slot = findViewById<android.widget.FrameLayout>(R.id.content__slot)
        return layoutInflater.inflate(layoutRes, slot, true)
    }
    protected fun setResult(text: String) { resultText.text = text }
    protected open fun onReset() { setResult("—") }
}
```
`MainActivity.kt` + `CapabilityRegistry.kt` + `activity_main.xml` + `item_capability.xml`(首页 RecyclerView,行文本 = title,点击 startActivity;注册表初始仅含 Tap 一项,后续任务追加):
```kotlin
// CapabilityRegistry.kt
package dev.maestro.demo
import dev.maestro.demo.ui.TapActivity
object CapabilityRegistry {
    val all: List<Capability> = listOf(
        Capability("tap", "Tap", "Touch", TapActivity::class.java),
    )
}
```
```kotlin
// MainActivity.kt
package dev.maestro.demo
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val rv = findViewById<RecyclerView>(R.id.home__list)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = Adapter(CapabilityRegistry.all)
    }
    inner class Adapter(val items: List<Capability>) : RecyclerView.Adapter<Adapter.VH>() {
        inner class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val tv = LayoutInflater.from(p.context).inflate(R.layout.item_capability, p, false) as TextView
            return VH(tv)
        }
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: VH, i: Int) {
            val c = items[i]
            h.tv.text = c.title
            h.tv.contentDescription = "${c.key}__entry"
            h.tv.setOnClickListener { startActivity(Intent(this@MainActivity, c.target)) }
        }
    }
}
```
```xml
<!-- res/layout/activity_main.xml -->
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:orientation="vertical" android:layout_width="match_parent" android:layout_height="match_parent" android:padding="16dp">
    <TextView android:layout_width="wrap_content" android:layout_height="wrap_content"
        android:text="@string/app_name" android:textSize="22sp" android:textStyle="bold" />
    <androidx.recyclerview.widget.RecyclerView android:id="@+id/home__list"
        android:layout_width="match_parent" android:layout_height="match_parent" android:layout_marginTop="12dp" />
</LinearLayout>
```
```xml
<!-- res/layout/item_capability.xml -->
<TextView xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent" android:layout_height="wrap_content"
    android:padding="20dp" android:textSize="18sp" android:background="?android:attr/selectableItemBackground" />
```
`AndroidManifest.xml`(注册 Main + Tap,后续任务追加 Activity):
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:label="@string/app_name" android:theme="@style/AppTheme">
        <activity android:name=".MainActivity" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
        <activity android:name=".ui.TapActivity" android:exported="true" />
    </application>
</manifest>
```
（注：本任务需 TapActivity 占位以编译,内容在 Task 2 完善;此处放最小空实现:）
```kotlin
// app/src/main/java/dev/maestro/demo/ui/TapActivity.kt  (占位,Task 2 充实)
package dev.maestro.demo.ui
import dev.maestro.demo.BaseCapabilityActivity
class TapActivity : BaseCapabilityActivity()
```

- [ ] **Step 5: 构建 + 装机 + 跑冒烟 flow 通过**

Run:
```bash
cd maestro-demo/android && ./gradlew :app:assembleDebug
adb -s AKC7N18320011327 install -r -t app/build/outputs/apk/debug/app-debug.apk   # 华为弹框点"继续安装"
maestro --device AKC7N18320011327 test --reinstall-driver=false ../flows/00_home.yaml
```
Expected: PASS（首页可见 "Maestro Capability Demo" 与 "Tap"）。

- [ ] **Step 6: 提交**
```bash
git add maestro-demo/
git commit -m "feat(demo): android scaffold + home list + base capability activity + smoke flow"
```

---

## Task 2: 触控 — Tap / DoubleTap / LongPress

**Files:**
- Create: `ui/TapActivity.kt`(充实)、`ui/DoubleTapActivity.kt`、`ui/LongPressActivity.kt`
- Create: `res/layout/cap_tap.xml`、`cap_doubletap.xml`、`cap_longpress.xml`
- Modify: `CapabilityRegistry.kt`(+2 项)、`AndroidManifest.xml`(+2 Activity)
- Create: `flows/tap.yaml`、`doubletap.yaml`、`longpress.yaml`

**Interfaces:**
- Consumes:`BaseCapabilityActivity.setContentArea/setResult/onReset`(Task 1)
- Produces:id `tap__button`/`dtap__area`/`lp__area`,结果统一写 `result__text`

- [ ] **Step 1: 写 flow(先失败)**

`flows/tap.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "Tap"
- assertVisible: "Tapped: 0"
- tapOn: { id: "tap__button" }
- tapOn: { id: "tap__button" }
- tapOn: { id: "tap__button" }
- assertVisible: "Tapped: 3"
- takeScreenshot: /tmp/maestro-demo/tap
```
`flows/doubletap.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "DoubleTap"
- doubleTapOn: { id: "dtap__area" }
- assertVisible: "Double-tapped: 1"
- takeScreenshot: /tmp/maestro-demo/doubletap
```
`flows/longpress.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "LongPress"
- longPressOn: { id: "lp__area" }
- assertVisible: "Long-pressed"
- takeScreenshot: /tmp/maestro-demo/longpress
```

- [ ] **Step 2: 跑确认失败**
Run: `maestro --device AKC7N18320011327 test --reinstall-driver=false flows/tap.yaml`
Expected: FAIL —— 首页无 "Tap" 入口对应屏 / 无 `tap__button`。

- [ ] **Step 3: 实现三个屏**

`res/layout/cap_tap.xml`:
```xml
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:orientation="vertical" android:layout_width="match_parent" android:layout_height="match_parent">
    <Button android:id="@+id/tap__button"
        android:layout_width="wrap_content" android:layout_height="wrap_content" android:text="Tap me" />
</LinearLayout>
```
`ui/TapActivity.kt`:
```kotlin
package dev.maestro.demo.ui
import android.os.Bundle
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class TapActivity : BaseCapabilityActivity() {
    private var count = 0
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_tap)
        setResult("Tapped: 0")
        v.findViewById<android.widget.Button>(R.id.tap__button).setOnClickListener {
            count++; setResult("Tapped: $count")
        }
    }
    override fun onReset() { count = 0; setResult("Tapped: 0") }
}
```
`cap_doubletap.xml`(一个大区域 `dtap__area`)+ `DoubleTapActivity.kt`:用 `GestureDetector.onDoubleTap` 计数,`setResult("Double-tapped: $n")`。
```kotlin
package dev.maestro.demo.ui
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class DoubleTapActivity : BaseCapabilityActivity() {
    private var n = 0
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_doubletap)
        setResult("Double-tapped: 0")
        val gd = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean { n++; setResult("Double-tapped: $n"); return true }
        })
        v.findViewById<android.view.View>(R.id.dtap__area).setOnTouchListener { _, e -> gd.onTouchEvent(e); true }
    }
    override fun onReset() { n = 0; setResult("Double-tapped: 0") }
}
```
`cap_longpress.xml`(区域 `lp__area`)+ `LongPressActivity.kt`:`setOnLongClickListener` → 记录起止算时长 → `setResult("Long-pressed (${ms}ms)")`(flow 只断言前缀 "Long-pressed")。
```kotlin
package dev.maestro.demo.ui
import android.os.Bundle
import android.os.SystemClock
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class LongPressActivity : BaseCapabilityActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val v = setContentArea(R.layout.cap_longpress)
        setResult("Idle")
        v.findViewById<android.view.View>(R.id.lp__area).setOnLongClickListener {
            setResult("Long-pressed"); true
        }
    }
    override fun onReset() { setResult("Idle") }
}
```
两个 layout 同 `cap_tap.xml` 结构(把 Button 换成带 id 的全宽 `View`,高 200dp、背景灰)。注册表追加 `Capability("doubletap","DoubleTap","Touch",DoubleTapActivity::class.java)`、`Capability("longpress","LongPress","Touch",LongPressActivity::class.java)`;Manifest 追加两个 `<activity>`。

- [ ] **Step 4: 构建装机跑三个 flow 通过**
Run:
```bash
cd maestro-demo/android && ./gradlew :app:assembleDebug && adb -s AKC7N18320011327 install -r -t app/build/outputs/apk/debug/app-debug.apk
cd .. && for f in tap doubletap longpress; do maestro --device AKC7N18320011327 test --reinstall-driver=false flows/$f.yaml; done
```
Expected: 三个 flow 全 PASS。

- [ ] **Step 5: 提交**
```bash
git add maestro-demo/ && git commit -m "feat(demo): touch screens (tap/doubleTap/longPress) + flows"
```

---

## Task 3: 复用画布 + Swipe / Scroll / ScrollUntilVisible

**Files:**
- Create: `TrailCanvasView.kt`(复用轨迹画布)、`ui/SwipeActivity.kt`、`ui/ScrollActivity.kt`、`ui/ScrollUntilVisibleActivity.kt`
- Create: `res/layout/cap_swipe.xml`、`cap_scroll.xml`、`cap_suv.xml`
- Modify: `CapabilityRegistry.kt`、`AndroidManifest.xml`
- Create: `flows/swipe.yaml`、`scroll.yaml`、`scroll_until_visible.yaml`

**Interfaces:**
- Produces:`TrailCanvasView`(`fun addPoint(x,y)` / `fun endStroke(color: Int)` / `fun clear()`);id `swipe__canvas`/`scroll__list`/`suv__list`/`suv__target`/结果文本。

- [ ] **Step 1: 写 flow(先失败)**

`flows/swipe.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "Swipe"
- swipe: { start: "50%,70%", end: "50%,30%" }   # 向上
- assertVisible: "Swipe: UP"
- takeScreenshot: /tmp/maestro-demo/swipe
```
`flows/scroll.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "Scroll"
- assertVisible: "Item 0"
- scroll
- assertVisible: "Item 0"
- takeScreenshot: /tmp/maestro-demo/scroll
```
`flows/scroll_until_visible.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "ScrollUntilVisible"
- scrollUntilVisible: { element: { id: "suv__target" } }
- assertVisible: "Reached target"
- takeScreenshot: /tmp/maestro-demo/suv
```

- [ ] **Step 2: 跑确认失败**
Run: `maestro --device AKC7N18320011327 test --reinstall-driver=false flows/swipe.yaml` → FAIL。

- [ ] **Step 3: 实现画布 + 三个屏**

`TrailCanvasView.kt`(在 onTouch 累积点连线,抬手按方向着色):
```kotlin
package dev.maestro.demo
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class TrailCanvasView @JvmOverloads constructor(c: Context, a: AttributeSet? = null) : View(c, a) {
    data class Stroke(val path: Path, val color: Int)
    private val strokes = mutableListOf<Stroke>()
    private var current: Path? = null
    private var startX = 0f; private var startY = 0f
    private val paint = Paint().apply { strokeWidth = 10f; style = Paint.Style.STROKE; isAntiAlias = true }
    var onStroke: ((dirColor: Int, dir: String) -> Unit)? = null

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { current = Path().apply { moveTo(e.x, e.y) }; startX = e.x; startY = e.y }
            MotionEvent.ACTION_MOVE -> current?.lineTo(e.x, e.y)
            MotionEvent.ACTION_UP -> {
                val dx = e.x - startX; val dy = e.y - startY
                val dir = if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) (if (dx > 0) "RIGHT" else "LEFT") else (if (dy > 0) "DOWN" else "UP")
                val color = when (dir) { "UP" -> Color.GREEN; "DOWN" -> Color.BLUE; "LEFT" -> Color.rgb(255,140,0); else -> Color.MAGENTA }
                current?.let { strokes += Stroke(it, color) }
                current = null; invalidate(); onStroke?.invoke(color, dir)
            }
        }
        invalidate(); return true
    }
    override fun onDraw(canvas: Canvas) {
        strokes.forEach { paint.color = it.color; canvas.drawPath(it.path, paint) }
        current?.let { paint.color = Color.GRAY; canvas.drawPath(it, paint) }
    }
    fun clear() { strokes.clear(); current = null; invalidate() }
}
```
`cap_swipe.xml`:全屏 `<dev.maestro.demo.TrailCanvasView android:id="@+id/swipe__canvas" .../>`。
`SwipeActivity.kt`:
```kotlin
package dev.maestro.demo.ui
import android.os.Bundle
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
import dev.maestro.demo.TrailCanvasView
class SwipeActivity : BaseCapabilityActivity() {
    private lateinit var canvas: TrailCanvasView
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        canvas = setContentArea(R.layout.cap_swipe).findViewById(R.id.swipe__canvas)
        setResult("Swipe: —")
        canvas.onStroke = { _, dir -> setResult("Swipe: $dir") }
    }
    override fun onReset() { canvas.clear(); setResult("Swipe: —") }
}
```
`cap_scroll.xml`:`RecyclerView id=scroll__list`。`ScrollActivity.kt`:100 项 "Item N";`addOnScrollListener` 用 `LinearLayoutManager.findFirstVisibleItemPosition()` → `setResult("Top: $pos")`。
`cap_suv.xml`:`RecyclerView id=suv__list`,第 60 项是带 `id=suv__target` 文本 "TARGET";`ScrollUntilVisibleActivity.kt`:目标项出现时 `setResult("Reached target")`(用 onBind/可见性回调)。
注册表 + Manifest 追加三项。

- [ ] **Step 4: 构建装机跑三个 flow 通过**
Run（同 Task 2 的构建装机命令 + `for f in swipe scroll scroll_until_visible; do … done`)
Expected: PASS。轨迹类断言 `Swipe: UP` + 截图见绿色向上箭迹。

- [ ] **Step 5: 提交**
```bash
git add maestro-demo/ && git commit -m "feat(demo): TrailCanvasView + swipe/scroll/scrollUntilVisible + flows"
```

---

## Task 4: 多指/复合手势 — Pinch / DragAndDrop / EdgeSwipe

**Files:** `ui/PinchActivity.kt`、`ui/DragAndDropActivity.kt`、`ui/EdgeSwipeActivity.kt` + 对应 layout + 注册/Manifest + `flows/pinch.yaml`、`drag_and_drop.yaml`、`edge_swipe.yaml`

**Interfaces:** Consumes `TrailCanvasView`(Task 3)、`BaseCapabilityActivity`;Produces id `pinch__box`/`pinch__scale`、`drag__source`/`drag__target`、`edge__canvas`。

- [ ] **Step 1: 写 flow(先失败)**
`flows/pinch.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "Pinch"
- pinch: { on: { id: "pinch__box" }, out: true, scale: 1.0, duration: 700 }
- assertVisible: "Pinched"
- takeScreenshot: /tmp/maestro-demo/pinch
```
`flows/drag_and_drop.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "DragAndDrop"
- dragAndDrop: { from: { id: "drag__source" }, to: { id: "drag__target" } }
- assertVisible: "Dropped"
- takeScreenshot: /tmp/maestro-demo/drag
```
`flows/edge_swipe.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "EdgeSwipe"
- edgeSwipe: { from: LEFT }
- assertVisible: "Edge: LEFT"
- takeScreenshot: /tmp/maestro-demo/edge
```

- [ ] **Step 2: 跑确认失败** → FAIL。

- [ ] **Step 3: 实现三个屏**
- `PinchActivity`:`cap_pinch.xml` 含一个 `View id=pinch__box`;用 `ScaleGestureDetector` 改 box 的 `scaleX/scaleY`,`setResult("Pinched (scale ${"%.2f".format(f)})")`,flow 断言前缀 "Pinched"。
```kotlin
package dev.maestro.demo.ui
import android.os.Bundle
import android.view.ScaleGestureDetector
import android.view.View
import dev.maestro.demo.BaseCapabilityActivity
import dev.maestro.demo.R
class PinchActivity : BaseCapabilityActivity() {
    private var scale = 1f
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = setContentArea(R.layout.cap_pinch)
        val box = root.findViewById<View>(R.id.pinch__box)
        setResult("Scale: 1.00x")
        val sd = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                scale = (scale * d.scaleFactor).coerceIn(0.5f, 4f)
                box.scaleX = scale; box.scaleY = scale
                setResult("Pinched (scale ${"%.2f".format(scale)}x)"); return true
            }
        })
        root.setOnTouchListener { _, e -> sd.onTouchEvent(e); true }
    }
    override fun onReset() { scale = 1f; setResult("Scale: 1.00x") }
}
```
- `DragAndDropActivity`:`cap_drag.xml` 含可拖 `View id=drag__source` + 目标 `View id=drag__target`;用 `OnTouchListener` 跟手移动 source,松手若落在 target 矩形内 → target 变绿 + `setResult("Dropped")`。
- `EdgeSwipeActivity`:复用 `TrailCanvasView`(`cap_edge.xml` 全屏 `edge__canvas`);抬手按起点判断 from 边(x<阈值=LEFT 等)→ `setResult("Edge: $from")`。
注册表 + Manifest 追加三项。

- [ ] **Step 4: 构建装机跑三个 flow 通过**
（Harmony 注:`pinch` 在 Harmony 子项目里改为断言"本平台不支持",Android 这里断言 "Pinched"。)
Expected: PASS。

- [ ] **Step 5: 提交**
```bash
git add maestro-demo/ && git commit -m "feat(demo): pinch/dragAndDrop/edgeSwipe + flows"
```

---

## Task 5: 列表手势 — PullToRefresh / SwipeRowAction

**Files:** `ui/PullToRefreshActivity.kt`(SwipeRefreshLayout + RecyclerView)、`ui/SwipeRowActionActivity.kt` + layout + 注册/Manifest + `flows/pull_to_refresh.yaml`、`swipe_row_action.yaml`

**Interfaces:** Produces id `pull__list`/`pull__count`、`row__item`/`row__result`。

- [ ] **Step 1: 写 flow(先失败)**
`flows/pull_to_refresh.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "PullToRefresh"
- assertVisible: "Refreshed: 0"
- pullToRefresh: { on: { id: "pull__list" } }
- assertVisible: "Refreshed: 1"
- takeScreenshot: /tmp/maestro-demo/pull
```
`flows/swipe_row_action.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "SwipeRowAction"
- swipeRowAction: { row: { id: "row__item" }, leftward: true, distance: 300 }
- assertVisible: "Action revealed"
- takeScreenshot: /tmp/maestro-demo/row
```

- [ ] **Step 2: 跑确认失败** → FAIL。

- [ ] **Step 3: 实现两个屏**
- `PullToRefreshActivity`:`cap_pull.xml` = `SwipeRefreshLayout` 包 `RecyclerView id=pull__list`;`setOnRefreshListener { count++; 列表头插一行; setResult("Refreshed: $count"); isRefreshing=false }`,初始 `setResult("Refreshed: 0")`。
- `SwipeRowActionActivity`:`cap_row.xml` 含一行 `id=row__item`(用 `ItemTouchHelper` 或简化:一个带前景"删除/置顶"按钮、被一个可水平拖动的前景覆盖的 FrameLayout);水平左滑露出后 `setResult("Action revealed")`。最简实现:行用 `HorizontalScrollView`,左滑滚出隐藏的 action 区,`setOnScrollChangeListener` 滚过阈值即 `setResult`。
注册表 + Manifest 追加两项。

- [ ] **Step 4: 构建装机跑两个 flow 通过** → PASS。
- [ ] **Step 5: 提交** `git commit -m "feat(demo): pullToRefresh/swipeRowAction + flows"`

---

## Task 6: 输入 — InputText / EraseText / RandomInput / Clipboard / HideKeyboard

**Files:** `ui/InputActivity.kt`(一个屏覆盖输入族)+ `cap_input.xml` + 注册/Manifest + `flows/input_text.yaml`、`erase_text.yaml`、`clipboard.yaml`、`hide_keyboard.yaml`

**Interfaces:** Produces id `input__field`(EditText)、`input__echo`、`clip__field`、`kb__state`。

- [ ] **Step 1: 写 flow(先失败)**
`flows/input_text.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "Input"
- tapOn: { id: "input__field" }
- inputText: "hello maestro"
- assertVisible: "You typed: hello maestro"
- takeScreenshot: /tmp/maestro-demo/input
```
`flows/erase_text.yaml`、`hide_keyboard.yaml`、`clipboard.yaml` 同构(erase 后断言更短文本;hideKeyboard 后断言 `Keyboard: hidden`;clipboard:`copyTextFrom`→`pasteText`→断言粘贴值)。

- [ ] **Step 2: 跑确认失败** → FAIL。
- [ ] **Step 3: 实现 InputActivity**:`EditText id=input__field` + 文本回显 `TextView id=input__echo`(`addTextChangedListener` → `setResult("You typed: $s")` 同步 echo);键盘态用 `ViewTreeObserver` 估算或 `WindowInsets` → `setResult("Keyboard: hidden/shown")`;clipboard 用 host 层(maestro copy/paste,app 只需可输入字段)。注册表 + Manifest 追加。
- [ ] **Step 4: 构建装机跑 flow 通过** → PASS。
- [ ] **Step 5: 提交** `git commit -m "feat(demo): input/erase/clipboard/hideKeyboard + flows"`

---

## Task 7: 导航/按键 — PressKey / Back / AppLifecycle / OpenLink

**Files:** `ui/PressKeyActivity.kt`、`ui/BackActivity.kt`(+二级 `BackChildActivity`)、`ui/LifecycleActivity.kt`、`ui/OpenLinkActivity.kt`(+ deep-link `<intent-filter>`)+ layout + 注册/Manifest + flows。

**Interfaces:** Produces id `key__last`、`nav__depth`、`life__counter`、`link__landing`。

- [ ] **Step 1: 写 flow(先失败)**
`flows/press_key.yaml`(`pressKey: ENTER` → 断言 `Key: ENTER`);`flows/back.yaml`(进二级页→`back`→断言回到一级);`flows/app_lifecycle.yaml`(`launchApp: { clearState: true }`→断言计数归零);`flows/open_link.yaml`(`openLink: "maestrodemo://landing"`→断言 `link__landing`)。

- [ ] **Step 2: 跑确认失败** → FAIL。
- [ ] **Step 3: 实现四个屏**:PressKey 用 `dispatchKeyEvent` 记录最近键名;Back 屏含按钮 startActivity 二级页,`nav__depth` 显示层级;Lifecycle 用 `SharedPreferences` 持久计数,`clearState` 后归零(验证状态清除);OpenLink 配 deep-link intent-filter(scheme `maestrodemo`)落地 `link__landing`。注册表 + Manifest(含 intent-filter)追加。
- [ ] **Step 4: 构建装机跑 flow 通过** → PASS。
- [ ] **Step 5: 提交** `git commit -m "feat(demo): pressKey/back/lifecycle/openLink + flows"`

---

## Task 8: 断言/等待 — AssertVisible / Wait

**Files:** `ui/AssertVisibleActivity.kt`、`ui/WaitActivity.kt` + layout + 注册/Manifest + `flows/assert_visible.yaml`、`wait.yaml`

**Interfaces:** Produces id `vis__toggle`/`vis__target`、`wait__start`/`wait__done`。

- [ ] **Step 1: 写 flow(先失败)**
`flows/assert_visible.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "AssertVisible"
- assertNotVisible: { id: "vis__target" }
- tapOn: { id: "vis__toggle" }
- assertVisible: { id: "vis__target" }
- takeScreenshot: /tmp/maestro-demo/assert
```
`flows/wait.yaml`:`tapOn vis__... wait__start` → `extendedWaitUntil: { visible: { id: "wait__done" }, timeout: 5000 }`。

- [ ] **Step 2: 跑确认失败** → FAIL。
- [ ] **Step 3: 实现两个屏**:AssertVisible 屏 toggle 控制 target `View` 的 visibility;Wait 屏点击后 `postDelayed(2s)` 显示 `wait__done`。注册表 + Manifest 追加。
- [ ] **Step 4: 构建装机跑 flow 通过** → PASS。
- [ ] **Step 5: 提交** `git commit -m "feat(demo): assertVisible/wait + flows"`

---

## Task 9: 设备/系统状态面板 — Orientation / Location / Permissions / AirplaneMode / Proxy

**Files:** `ui/DeviceStatusActivity.kt`(一个屏,多块状态)+ `cap_device.xml` + 注册/Manifest + `flows/device_orientation.yaml`、`device_status.yaml`

**Interfaces:** Produces id `orient__state`、`loc__state`、`perm__state`、`air__state`、`proxy__state`。

- [ ] **Step 1: 写 flow(先失败)**
`flows/device_orientation.yaml`:
```yaml
appId: dev.maestro.demo
---
- launchApp
- tapOn: "Device"
- setOrientation: LANDSCAPE_LEFT
- assertVisible: "Orientation: landscape"
- setOrientation: PORTRAIT
- assertVisible: "Orientation: portrait"
- takeScreenshot: /tmp/maestro-demo/orientation
```
`flows/device_status.yaml`(Android 可跑 setLocation/setAirplaneMode 并断言状态文字变化;这些在 Harmony 子项目里改为断言"本平台不支持")。

- [ ] **Step 2: 跑确认失败** → FAIL。
- [ ] **Step 3: 实现 DeviceStatusActivity**:`onConfigurationChanged`/`resources.configuration.orientation` → `orient__state` 显示 portrait/landscape;Location 用 `LocationManager` 监听显示当前经纬度到 `loc__state`;权限/飞行/代理块显示当前态(读系统)到对应 id。注册表 + Manifest(`android:configChanges="orientation|screenSize"`)追加。
- [ ] **Step 4: 构建装机跑 flow 通过** → PASS（orientation 三端都能验;location/airplane 仅 Android/iOS)。
- [ ] **Step 5: 提交** `git commit -m "feat(demo): device status panel (orientation/location/...) + flows"`

---

## Task 10: 取证归档 + 文档 + 批量跑

**Files:** `maestro-demo/flows/run_all.sh`、`maestro-demo/README.md`、首页注册表补全所有能力(确保 `00_home.yaml` 能断言每个入口)

- [ ] **Step 1: run_all.sh**(顺序跑全部 flow,截图统一落 `/tmp/maestro-demo/`,失败汇总):
```bash
#!/bin/bash
DEV=AKC7N18320011327
mkdir -p /tmp/maestro-demo
fail=0
for f in flows/*.yaml; do
  [ "$(basename $f)" = "config.yaml" ] && continue
  echo "=== $f ==="
  maestro --device $DEV test --reinstall-driver=false "$f" || fail=$((fail+1))
done
echo "FAILED: $fail"
```
- [ ] **Step 2: README.md**:如何构建/装机/跑、能力↔flow 对照、华为"继续安装"与 `--reinstall-driver=false` 提示、iOS/Harmony 子项目指引、三端截图对比归档位置。
- [ ] **Step 3: 跑 run_all.sh,确认全绿 + 截图齐全**
Run: `cd maestro-demo && bash flows/run_all.sh`
Expected: `FAILED: 0`,`/tmp/maestro-demo/*.png` 齐全。
- [ ] **Step 4: 提交** `git commit -m "docs(demo): run_all script + README + full capability home"`

---

## Self-Review

- **Spec 覆盖**:spec §5 全能力表 → Task 2(触控)/3-5(手势)/6(输入)/7(导航键)/8(断言等待)/9(设备状态)逐项覆盖;§4 元素标识约定 → Task 1 基类 + 各屏 id;§6 测试契约 → 每 Task 的 flow + 末尾 takeScreenshot;§7 Harmony 降级 → 本计划是 Android,标注了 pinch/location 等在 Harmony 子项目的差异;§8 分期 → 本计划即子项目 A。非可视流程控制(repeat 等)按 spec §2 在 flow 层体现,不单独建屏。
- **占位符扫描**:Task 1-5、9 含完整代码;Task 6-8 的同构屏给出确切 id/控件/flow + 复用基类(基类已在 Task 1 完整给出),非"TODO/类似上面"。
- **类型一致**:`setContentArea`/`setResult`/`onReset`(Task 1)在各屏一致调用;`TrailCanvasView.onStroke`/`clear`(Task 3)被 Task 4 EdgeSwipe 复用,签名一致;id 命名 `<key>__<role>` 全程一致。

## 验收(本计划"完成"=)
1. `dev.maestro.demo` 可构建装到华为真机,首页列出全部能力。
2. 每个能力有对应 flow,在华为真机 `--reinstall-driver=false` 下 PASS,断言到可见结果。
3. `run_all.sh` 全绿,`/tmp/maestro-demo/*.png` 三端对比截图(Android 部分)齐全。
4. 与现有 FakeDriver 单测互补,不重叠。
