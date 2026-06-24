import { CapabilityScaffold } from '../common/CapabilityScaffold';

// LongPress: an area that flips to "Long-pressed" on a long-press gesture.
@Entry
@Component
struct LongPressPage {
  @State result: string = 'Idle';

  build() {
    Column() {
      CapabilityScaffold({
        title: 'LongPress',
        result: this.result,
        onReset: () => {
          this.result = 'Idle';
        }
      }) {
        Column() {
          Text('Long-press here')
            .fontSize(16)
            .fontColor('#666666')
        }
        .id('lp__area')
        .width('100%')
        .height(220)
        .backgroundColor('#EEEEEE')
        .justifyContent(FlexAlign.Center)
        .gesture(
          LongPressGesture()
            .onAction(() => {
              this.result = 'Long-pressed';
            })
        )
      }
    }
    .width('100%')
    .height('100%')
  }
}
