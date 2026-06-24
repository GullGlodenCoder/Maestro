import { CapabilityScaffold } from '../common/CapabilityScaffold';

// Pinch: supports manual pinch-to-zoom on device (PinchGesture), but Maestro's
// `pinch` command maps to a 2-pointer performGesture, which the HarmonyOS driver
// rejects (uitest input is single-pointer).  So the flow documents the gap; the
// box still scales if you pinch by hand.
@Entry
@Component
struct PinchPage {
  @State boxScale: number = 1.0;
  @State result: string = 'Scale: 1.00x';

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Pinch',
        result: this.result,
        onReset: () => {
          this.boxScale = 1.0;
          this.result = 'Scale: 1.00x';
        }
      }) {
        Column() {
          Text('Pinch: unsupported by the Maestro HarmonyOS driver')
            .id('pinch__note')
            .fontSize(14)
            .fontColor('#999999')
            .textAlign(TextAlign.Center)
          Text('(single-pointer uitest — pinch by hand to test)')
            .fontSize(12)
            .fontColor('#BBBBBB')
            .textAlign(TextAlign.Center)
            .margin({ top: 4, bottom: 24 })
          Column() {
            Text('PINCH').fontColor(Color.White)
          }
          .id('pinch__box')
          .width(120)
          .height(120)
          .backgroundColor('#3F51B5')
          .borderRadius(12)
          .justifyContent(FlexAlign.Center)
          .scale({ x: this.boxScale, y: this.boxScale })
        }
        .width('100%')
        .height('100%')
        .justifyContent(FlexAlign.Center)
        .gesture(
          PinchGesture()
            .onActionUpdate((event: GestureEvent) => {
              this.boxScale = Math.max(0.5, Math.min(4.0, event.scale));
              this.result = `Pinched (scale ${this.boxScale.toFixed(2)}x)`;
            })
        )
      }
    }
    .width('100%')
    .height('100%')
  }
}
