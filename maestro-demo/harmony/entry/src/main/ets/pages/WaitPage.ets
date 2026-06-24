import { CapabilityScaffold } from '../common/CapabilityScaffold';

// Wait: a button kicks off a 2s async task; the wait__done element appears when
// it finishes, so flows can exercise extendedWaitUntil.
@Entry
@Component
struct WaitPage {
  @State done: boolean = false;
  @State result: string = 'Idle';

  build() {
    Column() {
      CapabilityScaffold({
        title: 'Wait',
        result: this.result,
        onReset: () => {
          this.done = false;
          this.result = 'Idle';
        }
      }) {
        Column() {
          Button('Start 2s task')
            .id('wait__start')
            .onClick(() => {
              this.done = false;
              this.result = 'Working…';
              setTimeout(() => {
                this.done = true;
                this.result = 'Done';
              }, 2000);
            })
          if (this.done) {
            Text('DONE')
              .id('wait__done')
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
