import { CapabilityScaffold } from '../common/CapabilityScaffold';

// Tap: a button that increments a counter.  Flow taps it N times and asserts
// `Tapped: N` on result__text.
@Entry
@Component
struct TapPage {
  @State count: number = 0;
  @State result: string = 'Tapped: 0';

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Tap',
        result: this.result,
        onReset: () => {
          this.count = 0;
          this.result = 'Tapped: 0';
        }
      }) {
        Button('Tap me')
          .id('tap__button')
          .onClick(() => {
            this.count++;
            this.result = `Tapped: ${this.count}`;
          })
      }
    }
    .width('100%')
    .height('100%')
  }
}
