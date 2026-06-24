import { CapabilityScaffold } from '../common/CapabilityScaffold';

// SwipeRowAction: a row that slides left under a PanGesture to reveal a hidden
// action (id row__action).  Sliding past a threshold latches it open and reports
// "Action revealed".
@Entry
@Component
struct SwipeRowActionPage {
  @State result: string = 'Swipe the row left';
  @State rowOffsetX: number = 0;
  @State revealed: boolean = false;

  build() {
    Column() {
      CapabilityScaffold({
        title: 'SwipeRowAction',
        result: this.result,
        onReset: () => {
          this.rowOffsetX = 0;
          this.revealed = false;
          this.result = 'Swipe the row left';
        }
      }) {
        Stack({ alignContent: Alignment.End }) {
          Row() {
            Text('Archive').fontColor(Color.White)
          }
          .id('row__action')
          .width(140)
          .height(72)
          .backgroundColor('#4CAF50')
          .justifyContent(FlexAlign.Center)

          Row() {
            Text('Swipe me left').fontSize(16).fontColor('#333333')
          }
          .id('row__item')
          .width('100%')
          .height(72)
          .padding({ left: 16 })
          .backgroundColor('#FAFAFA')
          .translate({ x: this.rowOffsetX })
          .gesture(
            PanGesture()
              .onActionUpdate((event: GestureEvent) => {
                this.rowOffsetX = Math.min(0, Math.max(-140, event.offsetX));
              })
              .onActionEnd((event: GestureEvent) => {
                if (event.offsetX < -70) {
                  this.rowOffsetX = -140;
                  this.revealed = true;
                  this.result = 'Action revealed';
                } else {
                  this.rowOffsetX = 0;
                }
              })
          )
        }
        .width('100%')
        .margin({ top: 20 })
      }
    }
    .width('100%')
    .height('100%')
  }
}
