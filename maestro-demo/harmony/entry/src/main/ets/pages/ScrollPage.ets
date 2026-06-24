import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { range } from '../common/Util';

// Scroll: a 100-item list.  result shows the current top index (onScrollIndex).
@Entry
@Component
struct ScrollPage {
  @State result: string = 'Top: 0';
  private scroller: Scroller = new Scroller();
  private items: number[] = range(100);

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Scroll',
        result: this.result,
        onReset: () => {
          this.scroller.scrollEdge(Edge.Top);
          this.result = 'Top: 0';
        }
      }) {
        List({ scroller: this.scroller }) {
          ForEach(this.items, (i: number) => {
            ListItem() {
              Text(`Item ${i}`)
                .fontSize(18)
                .width('100%')
                .padding(18)
            }
          }, (i: number) => i.toString())
        }
        .id('scroll__list')
        .layoutWeight(1)
        .width('100%')
        .divider({ strokeWidth: 1, color: '#EEEEEE' })
        .onScrollIndex((first: number) => {
          this.result = `Top: ${first}`;
        })
      }
    }
    .width('100%')
    .height('100%')
  }
}
