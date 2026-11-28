// Stop and release every audio element on the page (pause, safety stop, deletion).
export function stopAllMedia() {
  if (typeof document === "undefined") return;
  document.querySelectorAll("audio").forEach((media) => {
    media.pause();
    media.removeAttribute("src");
    media.load();
  });
}
