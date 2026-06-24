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
];
