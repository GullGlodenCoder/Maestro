import { CapabilityScaffold } from '../common/CapabilityScaffold';

// Second level of the Back demo — reached from BackPage, popped by `back`.
@Entry
@Component
struct BackChildPage {
  build() {
    Column() {
      CapabilityScaffold({
        title: 'Back (child)',
        result: 'Depth: 2',
        onReset: () => {}
      }) {
        Column() {
          Text('Depth: 2')
            .id('nav__depth')
            .fontSize(18)
          Text('Press back to return')
            .fontSize(14)
            .fontColor('#666666')
            .margin({ top: 12 })
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
  }
}
