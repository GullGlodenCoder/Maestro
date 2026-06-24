import { CapabilityScaffold } from '../common/CapabilityScaffold';
import { range } from '../common/Util';

// PullToRefresh: an ArkUI Refresh wrapping a List.  Each pull increments a
// counter (result "Refreshed: N").
@Entry
@Component
struct PullToRefreshPage {
  @State isRefreshing: boolean = false;
  @State count: number = 0;
  @State result: string = 'Refreshed: 0';
  @State items: number[] = range(15);

  build() {
    Column() {
      CapabilityScaffold({
        title: 'PullToRefresh',
        result: this.result,
        onReset: () => {
          this.count = 0;
          this.result = 'Refreshed: 0';
          this.items = range(15);
        }
      }) {
        Refresh({ refreshing: $$this.isRefreshing }) {
          List() {
            ForEach(this.items, (i: number) => {
              ListItem() {
                Text(`Row ${i}`)
                  .fontSize(16)
                  .width('100%')
                  .padding(16)
              }
            }, (i: number) => i.toString())
          }
          .id('pull__list')
          .width('100%')
          .divider({ strokeWidth: 1, color: '#EEEEEE' })
        }
        .onRefreshing(() => {
          this.count++;
          this.result = `Refreshed: ${this.count}`;
          this.isRefreshing = false;
        })
        .layoutWeight(1)
        .width('100%')
      }
    }
    .width('100%')
    .height('100%')
  }
}
