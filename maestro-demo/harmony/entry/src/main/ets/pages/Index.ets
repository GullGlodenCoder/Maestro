import { router } from '@kit.ArkUI';
import { Capability, CAPABILITIES } from '../common/Capability';

// Home screen: lists every registered capability.  The List is itself the
// scroll surface.  Each row navigates to its capability page.
@Entry
@Component
struct Index {
  build() {
    Column() {
      Text('Maestro Capability Demo')
        .fontSize(22)
        .fontWeight(FontWeight.Bold)
        .width('100%')
        .padding({ top: 12, bottom: 12 })
        .id('home__title')
      List() {
        ForEach(CAPABILITIES, (cap: Capability) => {
          ListItem() {
            Text(cap.title)
              .fontSize(18)
              .width('100%')
              .padding(20)
              .id(`${cap.key}__entry`)
          }
          .onClick(() => {
            router.pushUrl({ url: cap.page });
          })
        }, (cap: Capability) => cap.key)
      }
      .layoutWeight(1)
      .width('100%')
      .divider({ strokeWidth: 1, color: '#E0E0E0' })
      .id('home__list')
    }
    .width('100%')
    .height('100%')
    .padding({ left: 16, right: 16 })
  }
}
