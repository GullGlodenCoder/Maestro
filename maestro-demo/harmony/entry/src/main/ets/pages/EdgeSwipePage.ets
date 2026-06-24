import { CapabilityScaffold } from '../common/CapabilityScaffold';

// EdgeSwipe: on HarmonyOS NEXT, edge-origin swipes (Maestro starts edgeSwipe at
// x=0) are consumed by the system gesture layer and never reach the app, so the
// flow documents that.  In-app detection still works for a swipe that starts
// inside the box (the .onTouch handler reports the direction it came from).
@Entry
@Component
struct EdgeSwipePage {
  @State result: string = 'Edge: —';
  @State areaColor: string = '#EEEEEE';
  private startX: number = -1;
  private startY: number = -1;

  build() {
    Column() {
      CapabilityScaffold({
        title: 'EdgeSwipe',
        result: this.result,
        onReset: () => {
          this.result = 'Edge: —';
          this.areaColor = '#EEEEEE';
        }
      }) {
        Column() {
          Text('Edge swipes are consumed by the HarmonyOS system gesture layer')
            .id('edge__note')
            .fontSize(14)
            .fontColor('#999999')
            .textAlign(TextAlign.Center)
          Text('(x=0 touches are not delivered to the app — swipe inside the box to test in-app detection)')
            .fontSize(12)
            .fontColor('#BBBBBB')
            .textAlign(TextAlign.Center)
            .margin({ top: 4, bottom: 12 })
          Column() {
            Text('Swipe inside here')
              .fontSize(14)
              .fontColor('#666666')
          }
          .id('edge__area')
          .width('100%')
          .layoutWeight(1)
          .backgroundColor(this.areaColor)
          .justifyContent(FlexAlign.Center)
        }
        .width('100%')
        .height('100%')
      }
    }
    .width('100%')
    .height('100%')
    .onTouch((event: TouchEvent) => {
      if (event.type === TouchType.Down && event.touches.length > 0) {
        this.startX = event.touches[0].windowX;
        this.startY = event.touches[0].windowY;
      } else if (event.type === TouchType.Up && this.startX >= 0) {
        const end = event.changedTouches.length > 0 ? event.changedTouches[0] : null;
        const endX: number = end != null ? end.windowX : this.startX;
        const endY: number = end != null ? end.windowY : this.startY;
        const dx: number = endX - this.startX;
        const dy: number = endY - this.startY;
        let edge: string;
        if (Math.abs(dx) > Math.abs(dy)) {
          edge = dx > 0 ? 'LEFT' : 'RIGHT';
        } else {
          edge = dy > 0 ? 'TOP' : 'BOTTOM';
        }
        this.result = `Edge: ${edge}`;
        this.areaColor = '#D1C4E9';
        this.startX = -1;
      }
    })
  }
}
