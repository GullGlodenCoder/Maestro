import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { window } from '@kit.ArkUI';

// Input family: inputText (input__field → "You typed: X"), eraseText, clipboard
// (copy input__field → paste into clip__field), and keyboard visibility
// (kb__state, driven by the window keyboard avoid-area).
@Entry
@Component
struct InputPage {
  @State typed: string = '';
  @State clipText: string = '';
  @State result: string = 'You typed: ';
  @State kbState: string = 'Keyboard: hidden';

  aboutToAppear(): void {
    window.getLastWindow(getContext(this)).then((win: window.Window) => {
      win.on('avoidAreaChange', (data: window.AvoidAreaOptions) => {
        if (data.type === window.AvoidAreaType.TYPE_KEYBOARD) {
          this.kbState = data.area.bottomRect.height > 0 ? 'Keyboard: shown' : 'Keyboard: hidden';
        }
      });
    });
  }

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Input',
        result: this.result,
        onReset: () => {
          this.typed = '';
          this.clipText = '';
          this.result = 'You typed: ';
        }
      }) {
        Column() {
          TextInput({ placeholder: 'Type here', text: this.typed })
            .id('input__field')
            .onChange((value: string) => {
              this.typed = value;
              this.result = `You typed: ${value}`;
            })
          Text(`Echo: ${this.typed}`)
            .id('input__echo')
            .fontSize(14)
            .fontColor('#666666')
            .width('100%')
            .margin({ top: 8 })

          TextInput({ placeholder: 'Paste target', text: this.clipText })
            .id('clip__field')
            .onChange((value: string) => {
              this.clipText = value;
            })
            .margin({ top: 20 })
          Text(`Clip: ${this.clipText}`)
            .id('clip__echo')
            .fontSize(14)
            .fontColor('#666666')
            .width('100%')
            .margin({ top: 8 })

          Text(this.kbState)
            .id('kb__state')
            .fontSize(14)
            .fontColor('#0066CC')
            .width('100%')
            .margin({ top: 20 })
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
  }
}
