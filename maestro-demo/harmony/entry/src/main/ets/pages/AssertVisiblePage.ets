import { CapabilityScaffold } from '../common/CapabilityScaffold';

// AssertVisible: a toggle that shows/hides a target element (conditional render),
// so flows can exercise assertNotVisible → tap → assertVisible.
@Entry
@Component
struct AssertVisiblePage {
  @State shown: boolean = false;

  build() {
    Column() {
      CapabilityScaffold({
        title: 'AssertVisible',
        result: this.shown ? 'Target visible' : 'Target hidden',
        onReset: () => {
          this.shown = false;
        }
      }) {
        Column() {
          Button(this.shown ? 'Hide target' : 'Show target')
            .id('vis__toggle')
            .onClick(() => {
              this.shown = !this.shown;
            })
          if (this.shown) {
            Text('TARGET VISIBLE')
              .id('vis__target')
              .fontSize(18)
              .fontColor('#4CAF50')
              .margin({ top: 20 })
          }
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
  }
}
