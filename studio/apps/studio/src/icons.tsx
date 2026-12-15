/** The Studio's own icons: 16 units square, lines of 1.4. */
const PATHS: Record<string, string> = {
  undo: 'M5.5 3 2.5 6l3 3M2.5 6H10a3.5 3.5 0 0 1 0 7H6',
  redo: 'M10.5 3l3 3-3 3M13.5 6H6a3.5 3.5 0 0 0 0 7h4',
  play: 'M4.5 3v10l8-5z',
  stop: 'M4 4h8v8H4z',
  data: 'M2.5 8h2.6l1.6-4.5 2.6 9L10.900 8h2.600',
  eye: 'M1.500 8S4 3.800 8 3.800 14.500 8 14.500 8 12 12.200 8 12.200 1.500 8 1.500 8ZM8 6.200a1.800 1.800 0 1 0 0 3.600 1.800 1.800 0 0 0 0-3.600Z',
  hidden: 'M2 2l12 12M6.300 4.100A6.500 6.500 0 0 1 8 3.800c4 0 6.500 4.200 6.500 4.200a11 11 0 0 1-2 2.400M10 11.900a6.300 6.300 0 0 1-2 .3C4 12.200 1.500 8 1.500 8a11 11 0 0 1 2.600-2.900',
  lock: 'M4 7.200h8v6H4zM5.500 7V5a2.500 2.500 0 0 1 5 0v2',
  unlock: 'M4 7.200h8v6H4zM5.500 7V5a2.500 2.500 0 0 1 4.800-1',
  trash: 'M2.500 4.200h11M6 4V2.500h4V4M4 4.200l.6 9.300h6.800l.6-9.300M6.600 6.800v4M9.400 6.800v4',
  plus: 'M8 3v10M3 8h10',
  close: 'M4 4l8 8M12 4l-8 8',
  up: 'M4 10l4-4 4 4',
  down: 'M4 6l4 4 4-4',
  right: 'M6 4l4 4-4 4',
  left: 'M10 4 6 8l4 4',
  copy: 'M5.500 5.500h8v8h-8zM10.500 5.500v-3h-8v8h3',
  group: 'M2.500 5V2.500H5M11 2.500h2.500V5M13.500 11v2.500H11M5 13.500H2.500V11M5.500 5.500h5v5h-5z',
  ungroup: 'M2.500 2.500h6v6h-6zM10.500 7.500h3v6h-6v-3',
  front: 'M6 2.500h7.500V10H6zM3.500 6H2.500v7.500H10v-1',
  back: 'M2.500 2.500H10V10H2.500zM12 6h1.500v7.500H6V12',
  'align-left': 'M2.500 2v12M5 4.500h8.500v2H5zM5 9.500h5v2H5z',
  'align-center': 'M8 2v12M3 4.500h10v2H3zM5 9.500h6v2H5z',
  'align-right': 'M13.500 2v12M2.500 4.500H11v2H2.500zM6 9.500h5v2H6z',
  'align-top': 'M2 2.500h12M4.500 5v8.500h2V5zM9.500 5v5h2V5z',
  'align-middle': 'M2 8h12M4.500 3v10h2V3zM9.500 5v6h2V5z',
  'align-bottom': 'M2 13.500h12M4.500 2.500V11h2V2.500zM9.500 6v5h2V6z',
  start: 'M2.500 7.500 8 3l5.500 4.500M4 6.500v6.500h8V6.500',
  open: 'M2.500 12.500v-9h4l1.500 2h5.500v7z',
  export: 'M8 10V2.500M5 5.500l3-3 3 3M2.500 10v3.500h11V10',
  warning: 'M8 2.500 14.500 13.500h-13zM8 6.500v3.200M8 11.400v.3',
  fit: 'M2.500 6V2.500H6M10 2.500h3.500V6M13.500 10v3.500H10M6 13.500H2.500V10',
  text: 'M3 4.500v-1.500h10v1.500M8 3v10M6 13h4',
  frame: 'M3 3h10v10H3z',
  shape: 'M8 2.500a5.500 5.500 0 1 0 0 11 5.500 5.500 0 0 0 0-11Z',
  icon: 'M8 2.500l1.600 3.600 3.900.4-2.900 2.600.8 3.900L8 11l-3.400 2 .8-3.900-2.900-2.600 3.900-.4z',
  image: 'M2.500 3h11v10h-11zM2.500 11l3.500-3.500 3 3 1.500-1.500 3 3M10.500 5.500v.8',
  progress: 'M2.500 6.500h11v3h-11zM2.500 8H8',
  gauge: 'M3.500 12a6 6 0 1 1 9 0M8 8.500l2.500-2.500',
  repeat: 'M2.500 3.500h11M2.500 8h11M2.500 12.500h11',
  slot: 'M3 5V3h2M7 3h2M11 3h2v2M13 7v2M13 11v2h-2M9 13H7M5 13H3v-2M3 9V7',
  use: 'M8 2.500 13 5.200v5.600L8 13.500 3 10.800V5.200zM3 5.200 8 8l5-2.800M8 8v5.500',
  button: 'M2.500 5.500h11v5h-11zM6 8h4',
  scroll: 'M4 2.500h8v11H4zM10 4.500v4',
  input: 'M2.500 5h11v6h-11zM5 6.800v2.400',
  pageHost: 'M2.500 3h11v10h-11zM2.500 5.500h11',
  more: 'M4 8h.01M8 8h.01M12 8h.01',
}

export function Icon({ name, size = 16 }: { name: string; size?: number }) {
  return (
    <svg className="icon" width={size} height={size} viewBox="0 0 16 16" fill="none" stroke="currentColor" strokeWidth={1.4} strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d={PATHS[name] ?? PATHS['frame']} />
    </svg>
  )
}
