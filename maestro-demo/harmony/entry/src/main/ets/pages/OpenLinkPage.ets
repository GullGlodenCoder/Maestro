import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { router } from '@kit.ArkUI';

// OpenLink: shows the deep link the app was launched/resumed with.  EntryAbility
// stashes the want uri into AppStorage('deepLink') and loads this page; opening
// maestrodemo://landing lands here with link__landing = "Landed: <uri>".
@Entry
@Component
struct OpenLinkPage {
  @StorageLink('deepLink') deepLink: string = '';

  build() {
    Column() {
      CapabilityScaffold({
        title: 'OpenLink',
        result: this.deepLink.length > 0 ? `Landed: ${this.deepLink}` : 'Awaiting deep link',
        onReset: () => {}
      }) {
        Column() {
          Text(this.deepLink.length > 0 ? `Landed: ${this.deepLink}` : 'Open maestrodemo://landing to deep-link here')
            .id('link__landing')
            .fontSize(16)
            .fontColor(this.deepLink.length > 0 ? '#0066CC' : '#999999')
            .width('100%')
          Button('Back to home')
            .margin({ top: 20 })
            .onClick(() => {
              router.replaceUrl({ url: 'pages/Index' });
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
