// Single source of truth for the home screen.  Each capability has a dedicated
// page; the home List renders one row per entry.  Append here as screens land.
export interface Capability {
  key: string;
  title: string;
  category: string;
  page: string; // router url, e.g. 'pages/TapPage'
}

export const CAPABILITIES: Capability[] = [
  { key: 'tap', title: 'Tap', category: 'Touch', page: 'pages/TapPage' },
  { key: 'doubletap', title: 'DoubleTap', category: 'Touch', page: 'pages/DoubleTapPage' },
  { key: 'longpress', title: 'LongPress', category: 'Touch', page: 'pages/LongPressPage' },
  { key: 'swipe', title: 'Swipe', category: 'Gesture', page: 'pages/SwipePage' },
  { key: 'scroll', title: 'Scroll', category: 'Gesture', page: 'pages/ScrollPage' },
  { key: 'scrolluntilvisible', title: 'ScrollUntilVisible', category: 'Gesture', page: 'pages/ScrollUntilVisiblePage' },
  { key: 'pinch', title: 'Pinch', category: 'Gesture', page: 'pages/PinchPage' },
  { key: 'draganddrop', title: 'DragAndDrop', category: 'Gesture', page: 'pages/DragAndDropPage' },
  { key: 'edgeswipe', title: 'EdgeSwipe', category: 'Gesture', page: 'pages/EdgeSwipePage' },
  { key: 'pulltorefresh', title: 'PullToRefresh', category: 'List', page: 'pages/PullToRefreshPage' },
  { key: 'swiperowaction', title: 'SwipeRowAction', category: 'List', page: 'pages/SwipeRowActionPage' },
  { key: 'input', title: 'Input', category: 'Input', page: 'pages/InputPage' },
  { key: 'presskey', title: 'PressKey', category: 'Navigation', page: 'pages/PressKeyPage' },
  { key: 'back', title: 'Back', category: 'Navigation', page: 'pages/BackPage' },
  { key: 'lifecycle', title: 'AppLifecycle', category: 'Navigation', page: 'pages/LifecyclePage' },
  { key: 'openlink', title: 'OpenLink', category: 'Navigation', page: 'pages/OpenLinkPage' },
  { key: 'assertvisible', title: 'AssertVisible', category: 'Assert', page: 'pages/AssertVisiblePage' },
  { key: 'wait', title: 'Wait', category: 'Assert', page: 'pages/WaitPage' },
  { key: 'device', title: 'Device', category: 'System', page: 'pages/DeviceStatusPage' },
];
