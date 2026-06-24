import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { range } from '../common/Util';

// ScrollUntilVisible: a 60-item list with a TARGET row (id suv__target) at
// index 35 — off-screen until Maestro scrolls down to it.
@Entry
@Component
struct ScrollUntilVisiblePage {
  @State result: string = 'Scroll to find TARGET';
  private items: number[] = range(60);

  build() {
    Column() {
      CapabilityScaffold({
        title: 'ScrollUntilVisible',
        result: this.result,
        onReset: () => {
          this.result = 'Scroll to find TARGET';
        }
      }) {
        List() {
          ForEach(this.items, (i: number) => {
            ListItem() {
              if (i === 35) {
                Text('TARGET')
                  .id('suv__target')
                  .fontSize(18)
                  .fontColor('#D32F2F')
                  .fontWeight(FontWeight.Bold)
                  .width('100%')
                  .padding(18)
              } else {
                Text(`Item ${i}`)
                  .fontSize(18)
                  .width('100%')
                  .padding(18)
              }
            }
          }, (i: number) => i.toString())
        }
        .id('suv__list')
        .layoutWeight(1)
        .width('100%')
        .divider({ strokeWidth: 1, color: '#EEEEEE' })
      }
    }
    .width('100%')
    .height('100%')
  }
}
