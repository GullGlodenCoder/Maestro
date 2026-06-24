import { CapabilityScaffold } from '../common/CapabilityScaffold';

// DragAndDrop: a SOURCE box draggable via PanGesture toward a TARGET drop zone.
// Maestro's dragAndDrop is a single-pointer drag (source center → target center),
// so a rightward pan past a threshold counts as a drop (target turns green).
@Entry
@Component
struct DragAndDropPage {
  @State result: string = 'Drag SOURCE → TARGET';
  @State srcOffsetX: number = 0;
  @State srcOffsetY: number = 0;
  @State dropped: boolean = false;

  build() {
    Column() {
      CapabilityScaffold({
        title: 'DragAndDrop',
        result: this.result,
        onReset: () => {
          this.srcOffsetX = 0;
          this.srcOffsetY = 0;
          this.dropped = false;
          this.result = 'Drag SOURCE → TARGET';
        }
      }) {
        Stack() {
          Column() {
            Text('TARGET').fontColor(Color.White)
          }
          .id('drag__target')
          .width(120)
          .height(120)
          .backgroundColor(this.dropped ? '#4CAF50' : '#9E9E9E')
          .borderRadius(12)
          .justifyContent(FlexAlign.Center)
          .position({ x: '58%', y: '38%' })

          Column() {
            Text('SOURCE').fontColor(Color.White)
          }
          .id('drag__source')
          .width(120)
          .height(120)
          .backgroundColor('#FF5722')
          .borderRadius(12)
          .justifyContent(FlexAlign.Center)
          .position({ x: '4%', y: '38%' })
          .translate({ x: this.srcOffsetX, y: this.srcOffsetY })
          .gesture(
            PanGesture()
              .onActionUpdate((event: GestureEvent) => {
                this.srcOffsetX = event.offsetX;
                this.srcOffsetY = event.offsetY;
              })
              .onActionEnd((event: GestureEvent) => {
                if (event.offsetX > 120) {
                  this.dropped = true;
                  this.result = 'Dropped';
                } else {
                  this.srcOffsetX = 0;
                  this.srcOffsetY = 0;
                }
              })
          )
        }
        .width('100%')
        .height('100%')
      }
    }
    .width('100%')
    .height('100%')
  }
}
