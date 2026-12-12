// Scroll-in animation with Motion. Mark an element with data-reveal to fade it up as it enters
// the screen, or data-reveal="stagger" to bring its children in one after another.
// With reduced motion on, elements only fade: nothing slides or blurs.
import { animate, inView, stagger } from 'motion';

export const reducedMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

/** Fades targets in one after another, rising into place unless reduced motion is on. */
export function enter(targets: Element[] | string, distance = 24, startDelay = 0) {
  const keyframes = reducedMotion()
    ? { opacity: [0, 1] }
    : { opacity: [0, 1], y: [distance, 0], filter: ['blur(6px)', 'blur(0px)'] };
  return animate(targets, keyframes, { duration: 0.75, ease: [0.22, 1, 0.36, 1], delay: stagger(0.08, { startDelay }) });
}

export function reveal(root: ParentNode = document) {
  root.querySelectorAll<HTMLElement>('[data-reveal]').forEach((element) => {
    const targets = element.dataset.reveal === 'stagger' ? [...element.children] as HTMLElement[] : [element];
    targets.forEach((target) => { target.style.opacity = '0'; });
    inView(element, () => { enter(targets); }, { amount: 0.2 });
  });
}
