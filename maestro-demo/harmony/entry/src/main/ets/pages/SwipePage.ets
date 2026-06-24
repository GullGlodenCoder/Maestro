import { CapabilityScaffold } from '../common/CapabilityScaffold';

// Swipe: a PanGesture area that reports the dominant swipe direction and tints
// itself by direction (UP=green, DOWN=blue, LEFT=orange, RIGHT=pink).
@Entry
@Component
struct SwipePage {
  @State result: string = 'Swipe: —';
  @State areaColor: string = '#EEEEEE';

  private colorFor(dir: string): string {
    switch (dir) {
      case 'UP': return '#C8E6C9';
      case 'DOWN': return '#BBDEFB';
      case 'LEFT': return '#FFE0B2';
      default: return '#F8BBD0';
    }
  }

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Swipe',
        result: this.result,
        onReset: () => {
          this.result = 'Swipe: —';
          this.areaColor = '#EEEEEE';
        }
      }) {
        Column() {
          Text('Swipe in any direction')
            .fontSize(16)
            .fontColor('#666666')
        }
        .id('swipe__area')
        .width('100%')
        .height('100%')
        .backgroundColor(this.areaColor)
        .justifyContent(FlexAlign.Center)
        .gesture(
          PanGesture()
            .onActionEnd((event: GestureEvent) => {
              const dx: number = event.offsetX;
              const dy: number = event.offsetY;
              let dir: string;
              if (Math.abs(dx) > Math.abs(dy)) {
                dir = dx > 0 ? 'RIGHT' : 'LEFT';
              } else {
                dir = dy > 0 ? 'DOWN' : 'UP';
              }
              this.result = `Swipe: ${dir}`;
              this.areaColor = this.colorFor(dir);
            })
        )
      }
    }
    .width('100%')
    .height('100%')
  }
}
