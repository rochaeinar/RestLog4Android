# Rest Log4 Android
![Overview](https://github.com/rochaeinar/RestLog4Android/blob/master/ContextOverview.png)


# Configuration

* Add the JitPack repository to your "build.gradle" (project file) at the end of repositories:

		allprojects {
			repositories {
			        //..
			        maven { url "https://jitpack.io" }
			}
		}

* Add the dependency in "build.gradle" (module file)

		dependencies {
		        implementation 'com.github.rochaeinar:RestLog4Android:1.0.2'
		}
    
    
# Basic Usage
		 Log.w("RestLog", "Hello", "World");
    
    
# Advanced usage
## Add a Json configuration file: asets/rest-log.json

```
{
  "enabled": true,
  "avoidDuplicated": false,
  "maxFileSizeMb": 3,
  "maxRecordNumber": 100,
  "level": "verbose",
  "deleteAfter": 30,
  "appenders": [
    {
      "type": "rest",
      "host": "http://localhost:3000"
    },
    {
      "type": "console"
    },
    {
      "type": "logcat"
    },
    {
      "type": "database",
      "nameFormat": "yyyy-MM-dd",
      "path": "logs"
    },
    {
      "type": "file",
      "nameFormat": "yyyy-MM-dd",
      "format": "txt",
      "path": "logs"
    },
    {
      "type": "overlay",
      "keepScreenOn": true
    }
  ],
  "filters": [
    {
      "field": "message",
      "value": "h",
      "filterOperator": "contains"
    }
  ]
}
```

# On-device log panel

A floating console drawn on top of the running app: drag it, resize it, read the logs on
the device itself — no cable, no PC, no logcat. Useful on a tester's phone, on a device
that is not next to you, or in the field.

It is just another appender, so it receives exactly what the file and REST appenders
receive, already filtered by the global `level` and `filters`. Existing call sites do not
change: `Log.d(...)` already feeds it.

## Turning it on

From the configuration file:

```
{
  "type": "overlay",
  "enabled": true,
  "keepScreenOn": true,
  "level": "debug",
  "maxEntries": 300,
  "opacity": 0.75,
  "textSize": 11,
  "startCollapsed": true,
  "rememberPosition": true,
  "systemOverlay": false,
  "force": false
}
```

Or programmatically, at any point:

```java
LogOverlay.enable(new LogOverlayConfig()
        .keepScreenOn(true)
        .level(Level.DEBUG)
        .maxEntries(500)
        .startCollapsed(true));
```

| Setting | Default | Meaning |
| --- | --- | --- |
| `enabled` | `true` | Set to `false` to keep the appender declared but the panel off. |
| `keepScreenOn` | `false` | Holds the display awake while the panel is on screen, so logs can be watched hands-free. |
| `level` | `verbose` | Panel-only threshold. Can be stricter than the global one, never looser. |
| `maxEntries` | `300` | Lines kept in memory; the oldest are dropped. |
| `opacity` | `0.75` | Background opacity, `0.1`–`1.0`. |
| `textSize` | `11` | Console text size, in sp. |
| `startCollapsed` | `false` | Starts as a small bubble; a tap expands it. |
| `rememberPosition` | `true` | Persists position, size and collapsed state across launches. |
| `systemOverlay` | `false` | Draws over other apps. Needs `SYSTEM_ALERT_WINDOW` (see below). |
| `force` | `false` | Shows the panel on a non-debuggable build too. |

## Controls

`FIND` opens a live filter over tag and message · `PAUSE` freezes the view while the buffer
keeps filling · `SHARE` exports the visible lines as plain text · `CLR` empties it · `X`
collapses it into a bubble. Drag by the title, resize by the handle at the bottom right.

A **tap** on the bubble expands the panel again; a **long press** on it turns the panel off.

## API

```java
LogOverlay.enable();                  // defaults
LogOverlay.enable(config);            // explicit configuration
LogOverlay.disable();
LogOverlay.toggle();
LogOverlay.isEnabled();
LogOverlay.clear();
LogOverlay.setPaused(true);
LogOverlay.setLevel(Level.WARN);
LogOverlay.setKeepScreenOn(true);
LogOverlay.setTextFilter("network");
LogOverlay.export();                  // visible lines as plain text
LogOverlay.canDrawSystemOverlay();
```

## Notes

* **Debug builds only by default.** `enable()` is ignored when the app is not debuggable, so
  a forgotten call cannot ship the panel to users. Pass `force(true)` to override.
* **Drawing over other apps** (`systemOverlay`) needs the `SYSTEM_ALERT_WINDOW` permission,
  which the user has to grant by hand. The library does not declare it — add it to *your*
  manifest if you want that mode, send the user to
  `Settings.ACTION_MANAGE_OVERLAY_PERMISSION`, and check `LogOverlay.canDrawSystemOverlay()`.
  Without the grant the panel silently stays inside the app instead of failing.
* **The panel follows the foreground activity.** It is re-attached on every resume, and the
  buffer lives outside the view, so a rotation or a navigation does not lose history.
* **`maxRecordNumber` applies first.** Once the daily record cap is reached, logs stop
  reaching *every* appender, the panel included.

