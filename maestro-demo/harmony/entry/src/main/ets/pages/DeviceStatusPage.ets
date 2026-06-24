import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { display } from '@kit.ArkUI';

// Device/system panel.  Orientation is live (display change listener) and driven
// by Maestro's setOrientation (needs the uitest daemon agent on device).  The
// other system controls (location / airplane / proxy / permissions) throw on the
// HarmonyOS driver, so they are shown as unsupported.
@Entry
@Component
struct DeviceStatusPage {
  @State orientation: string = 'Orientation: portrait';

  aboutToAppear(): void {
    this.update();
    display.on('change', (id: number) => {
      this.update();
    });
  }

  aboutToDisappear(): void {
    display.off('change');
  }

  private update(): void {
    const d = display.getDefaultDisplaySync();
    this.orientation = d.width > d.height ? 'Orientation: landscape' : 'Orientation: portrait';
  }

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Device',
        result: this.orientation,
        onReset: () => {}
      }) {
        Column() {
          Text(this.orientation)
            .id('orient__state')
            .fontSize(16)
            .fontColor('#0066CC')
            .width('100%')
            .margin({ bottom: 20 })
          Text('Location: not supported by the Maestro HarmonyOS driver')
            .id('loc__state')
            .fontSize(13)
            .fontColor('#999999')
            .width('100%')
            .margin({ bottom: 8 })
          Text('AirplaneMode: not supported by the Maestro HarmonyOS driver')
            .id('air__state')
            .fontSize(13)
            .fontColor('#999999')
            .width('100%')
            .margin({ bottom: 8 })
          Text('Permissions: not supported by the Maestro HarmonyOS driver')
            .id('perm__state')
            .fontSize(13)
            .fontColor('#999999')
            .width('100%')
            .margin({ bottom: 8 })
          Text('Proxy: not supported by the Maestro HarmonyOS driver')
            .id('proxy__state')
            .fontSize(13)
            .fontColor('#999999')
            .width('100%')
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
  }
}
