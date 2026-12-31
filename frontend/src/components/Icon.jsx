const paths = {
  arrow: "M5 12h14m-6-6 6 6-6 6",
  back: "M19 12H5m6-6-6 6 6 6",
  search: "m21 21-4.4-4.4M19 10.5a8.5 8.5 0 1 1-17 0 8.5 8.5 0 0 1 17 0Z",
  bag: "M5 7h14l1 14H4L5 7Zm3 0V6a4 4 0 0 1 8 0v1",
  user: "M20 21v-2a7 7 0 0 0-14 0v2M16 7a4 4 0 1 1-8 0 4 4 0 0 1 8 0Z",
  edit: "m16 3 5 5M4 20l5-1L21 7a2.8 2.8 0 0 0-4-4L5 15l-1 5Z",
  grid: "M3 3h7v7H3V3Zm11 0h7v7h-7V3ZM3 14h7v7H3v-7Zm11 0h7v7h-7v-7Z",
  phone:
    "M7 2h10a1 1 0 0 1 1 1v18a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V3a1 1 0 0 1 1-1Zm3 17h4",
  laptop: "M4 4h16v12H4V4ZM2 20h20l-2-4H4l-2 4Z",
  tv: "M3 4h18v13H3V4Zm5 17h8m-4-4v4",
  washer: "M4 2h16v20H4V2Zm0 5h16M8 4h.01M15 14a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z",
  fridge: "M6 2h12v20H6V2Zm0 7h12M9 5v1m0 7v3",
  chart: "M3 3v18h18M8 16v-5m5 5V6m5 10v-8",
  eye: "M2 12s3.5-7 10-7 10 7 10 7-3.5 7-10 7S2 12 2 12Zm13 0a3 3 0 1 1-6 0 3 3 0 0 1 6 0Z",
  check: "m5 12 4 4L19 6",
  close: "m6 6 12 12M6 18 18 6",
  chevron: "m9 5 7 7-7 7",
  refresh: "M20 7V2l-3 3a8 8 0 1 0 3 10M20 7h-5",
  filter: "M4 7h16M7 12h10m-7 5h4",
  box: "m12 2 9 5v10l-9 5-9-5V7l9-5Zm0 10 9-5M12 12 3 7m9 5v10M7.5 4.5l9 5",
  logout: "M9 3H4v18h5m5-5 4-4-4-4m-6 4h13",
  bolt: "m13 2-9 12h7l-1 8 10-13h-7V2Z",
  shield: "m12 2 8 3v6c0 5-8 11-8 11S4 16 4 11V5l8-3Zm-4 9 3 3 5-5",
  download: "M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5",
};

export default function Icon({ name, size = 20, ...props }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.7"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      {...props}
    >
      <path d={paths[name] || paths.box} />
    </svg>
  );
}
