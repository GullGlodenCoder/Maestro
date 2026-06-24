// Shared chrome for every capability screen: a title bar, a content slot, a
// result label (id `result__text` — the flow assertion point), and a Reset
// button (id `reset__button`).  Mirrors Android's BaseCapabilityActivity.
@Component
export struct CapabilityScaffold {
  @Prop title: string = '';
  @Prop result: string = '';
  onReset: () => void = () => {};
  @BuilderParam content: () => void;

  build() {
    Column() {
      Text(this.title)
        .fontSize(20)
        .fontWeight(FontWeight.Bold)
        .width('100%')
        .id('title__text')
      Column() {
        this.content()
      }
      .layoutWeight(1)
      .width('100%')
      .alignItems(HorizontalAlign.Start)
      .margin({ top: 12 })
      Text(this.result)
        .fontSize(16)
        .fontColor('#0066CC')
        .width('100%')
        .id('result__text')
      Button('Reset')
        .margin({ top: 8 })
        .onClick(() => { this.onReset(); })
        .id('reset__button')
    }
    .width('100%')
    .height('100%')
    .padding(16)
    .alignItems(HorizontalAlign.Start)
  }
}
