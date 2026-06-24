import { CapabilityScaffold } from '../common/CapabilityScaffold';

// DoubleTap: a big area that counts double-taps via TapGesture(count: 2).
@Entry
@Component
struct DoubleTapPage {
  @State n: number = 0;
  @State result: string = 'Double-tapped: 0';

  build() {
    Column() {
      CapabilityScaffold({
        title: 'DoubleTap',
        result: this.result,
        onReset: () => {
          this.n = 0;
          this.result = 'Double-tapped: 0';
        }
      }) {
        Column() {
          Text('Double-tap here')
            .fontSize(16)
            .fontColor('#666666')
        }
        .id('dtap__area')
        .width('100%')
        .height(220)
        .backgroundColor('#EEEEEE')
        .justifyContent(FlexAlign.Center)
        .gesture(
          TapGesture({ count: 2 })
            .onAction(() => {
              this.n++;
              this.result = `Double-tapped: ${this.n}`;
            })
        )
      }
    }
    .width('100%')
    .height('100%')
  }
}
