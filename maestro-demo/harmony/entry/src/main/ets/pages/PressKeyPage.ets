import { CapabilityScaffold } from '../common/CapabilityScaffold';

// PressKey: reports the last key Maestro pressed.  A focused TextInput catches
// ENTER via onSubmit; the page-root onKeyEvent catches other key codes.
@Entry
@Component
struct PressKeyPage {
  @State result: string = 'Key: —';

  private keyName(code: number): string {
    switch (code) {
      case 2054: return 'ENTER';
      case 2055: return 'BACKSPACE';
      case 2049: return 'SPACE';
      case 2058: return 'TAB';
      default: return `code ${code}`;
    }
  }

  build() {
    Column() {
      CapabilityScaffold({
        title: 'PressKey',
        result: this.result,
        onReset: () => {
          this.result = 'Key: —';
        }
      }) {
        Column() {
          TextInput({ placeholder: 'Focus here, then press a key' })
            .id('key__field')
            .defaultFocus(true)
            .onSubmit(() => {
              this.result = 'Key: ENTER';
            })
          Text(this.result)
            .id('key__last')
            .fontSize(16)
            .margin({ top: 16 })
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
    .onKeyEvent((event: KeyEvent) => {
      if (event.type === KeyType.Down) {
        this.result = `Key: ${this.keyName(event.keyCode)}`;
      }
    })
  }
}
