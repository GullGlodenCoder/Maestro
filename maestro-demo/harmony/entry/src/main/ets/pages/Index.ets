import { router } from '@kit.ArkUI';
import { Capability, CAPABILITIES } from '../common/Capability';

// Home screen: a compact 2-column grid of every registered capability so they
// all fit on one screen (no scrolling needed to reach any entry).  Each cell
// navigates to its capability page.
@Entry
@Component
struct Index {
  build() {
    Column() {
      Text('Maestro Capability Demo')
        .fontSize(20)
        .fontWeight(FontWeight.Bold)
        .width('100%')
        .padding({ top: 10, bottom: 10 })
        .id('home__title')
      Grid() {
        ForEach(CAPABILITIES, (cap: Capability) => {
          GridItem() {
            Text(cap.title)
              .fontSize(15)
              .fontColor('#1A1A1A')
              .textAlign(TextAlign.Center)
              .width('100%')
              .height(52)
              .backgroundColor('#F0F0F0')
              .borderRadius(8)
              .id(`${cap.key}__entry`)
          }
          .onClick(() => {
            router.pushUrl({ url: cap.page });
          })
        }, (cap: Capability) => cap.key)
      }
      .columnsTemplate('1fr 1fr')
      .columnsGap(8)
      .rowsGap(8)
      .layoutWeight(1)
      .width('100%')
      .id('home__list')
    }
    .width('100%')
    .height('100%')
    .padding({ left: 12, right: 12 })
  }
}
