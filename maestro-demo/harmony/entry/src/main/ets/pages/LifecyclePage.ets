import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { preferences } from '@kit.ArkData';

// AppLifecycle: a counter persisted in preferences.  It survives a normal
// relaunch but resets to 0 after launchApp { clearState: true } wipes app data.
@Entry
@Component
struct LifecyclePage {
  @State count: number = 0;
  @State result: string = 'Count: 0';
  private store: preferences.Preferences | null = null;

  aboutToAppear(): void {
    preferences.getPreferences(getContext(this), 'lifecycle').then((p: preferences.Preferences) => {
      this.store = p;
      this.count = p.getSync('count', 0) as number;
      this.result = `Count: ${this.count}`;
    });
  }

  private persist(): void {
    this.result = `Count: ${this.count}`;
    if (this.store != null) {
      this.store.putSync('count', this.count);
      this.store.flush();
    }
  }

  build() {
    Column() {
      CapabilityScaffold({
        title: 'AppLifecycle',
        result: this.result,
        onReset: () => {
          this.count = 0;
          this.persist();
        }
      }) {
        Column() {
          Text('Counter persists across launches; clearState resets it')
            .fontSize(13)
            .fontColor('#999999')
            .margin({ bottom: 16 })
          Button('Increment')
            .id('life__inc')
            .onClick(() => {
              this.count++;
              this.persist();
            })
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
  }
}
