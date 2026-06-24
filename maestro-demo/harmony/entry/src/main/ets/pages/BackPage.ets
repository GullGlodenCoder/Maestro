import { router } from '@kit.ArkUI';
import { CapabilityScaffold } from '../common/CapabilityScaffold';

// Back: a two-level router stack.  "Go deeper" pushes BackChildPage (Depth: 2);
// Maestro's `back` pops it, returning here (Depth: 1).
@Entry
@Component
struct BackPage {
  build() {
    Column() {
      CapabilityScaffold({
        title: 'Back',
        result: 'Depth: 1',
        onReset: () => {}
      }) {
        Column() {
          Text('Depth: 1')
            .id('nav__depth')
            .fontSize(18)
            .margin({ bottom: 16 })
          Button('Go deeper')
            .id('nav__go_child')
            .onClick(() => {
              router.pushUrl({ url: 'pages/BackChildPage' });
            })
        }
        .width('100%')
        .alignItems(HorizontalAlign.Start)
      }
    }
    .width('100%')
    .height('100%')
  }
}
