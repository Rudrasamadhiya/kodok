// The Launch rocket in 3D: faceted like the icon, with a flickering flame, exhaust and stars.
// Loaded only on pages that show it. Pauses off-screen and in hidden tabs. With reduced motion
// on, the rocket only turns slowly in place: no bobbing, no cursor tilt, no drifting stars.
import {
  AdditiveBlending,
  BufferAttribute,
  BufferGeometry,
  Color,
  ConeGeometry,
  DirectionalLight,
  ExtrudeGeometry,
  Group,
  HemisphereLight,
  LatheGeometry,
  Mesh,
  MeshBasicMaterial,
  MeshStandardMaterial,
  NormalBlending,
  OctahedronGeometry,
  PerspectiveCamera,
  PointLight,
  Points,
  PointsMaterial,
  Scene,
  Shape,
  Vector2,
  WebGLRenderer,
} from 'three';

// The icon's palette: cool on the left, warm on the right, darker towards the base.
const VIOLET = new Color('#7f52ff');
const BLUE = new Color('#3d5afe');
const MAGENTA = new Color('#c2378f');
const ORANGE = new Color('#ff7a2f');
const NAVY = new Color('#1c1446');

/** Colours each triangle by where it faces, so the flat facets read like the icon's. */
function paintFacets(geometry: BufferGeometry, tint: (x: number, y: number) => Color) {
  const flat = geometry.index ? geometry.toNonIndexed() : geometry;
  const position = flat.getAttribute('position');
  const colors = new Float32Array(position.count * 3);
  for (let i = 0; i < position.count; i += 3) {
    const x = (position.getX(i) + position.getX(i + 1) + position.getX(i + 2)) / 3;
    const y = (position.getY(i) + position.getY(i + 1) + position.getY(i + 2)) / 3;
    const z = (position.getZ(i) + position.getZ(i + 1) + position.getZ(i + 2)) / 3;
    const color = tint(x + z * 0.6, y);
    for (let k = 0; k < 3; k++) color.toArray(colors, (i + k) * 3);
  }
  flat.setAttribute('color', new BufferAttribute(colors, 3));
  flat.computeVertexNormals();
  return flat;
}

const bodyTint = (side: number, height: number) => {
  const warm = new Color().lerpColors(VIOLET, MAGENTA, 0.5);
  const base = side < 0 ? new Color().lerpColors(BLUE, VIOLET, 0.55) : warm.lerp(ORANGE, Math.max(0, side) * 0.35);
  return base.lerp(NAVY, Math.max(0, 0.6 - height) * 0.35);
};

function buildRocket() {
  const rocket = new Group();
  const material = new MeshStandardMaterial({ vertexColors: true, flatShading: true, roughness: 0.42, metalness: 0.12 });

  // Body: a six-sided lathe, so every face is a flat facet.
  const profile = [
    [0, 2.25], [0.42, 1.45], [0.62, 0.7], [0.6, 0.05], [0.42, -0.55], [0, -0.72],
  ].map(([x, y]) => new Vector2(x, y));
  rocket.add(new Mesh(paintFacets(new LatheGeometry(profile, 6), bodyTint), material));

  // Window: a dark diamond on the front.
  const porthole = new Mesh(new OctahedronGeometry(0.2, 0), new MeshStandardMaterial({ color: NAVY, flatShading: true, roughness: 0.2, metalness: 0.5 }));
  porthole.scale.set(1, 1.35, 0.5);
  porthole.position.set(0, 0.85, 0.56);
  rocket.add(porthole);

  // Three swept fins.
  const fin = new Shape();
  fin.moveTo(0, 0.55);
  fin.lineTo(0.95, -0.35);
  fin.lineTo(0.9, -0.85);
  fin.lineTo(0, -0.35);
  fin.closePath();
  const finGeometry = new ExtrudeGeometry(fin, { depth: 0.08, bevelEnabled: false });
  finGeometry.translate(0.4, 0, -0.04);
  for (let i = 0; i < 3; i++) {
    const angle = (i / 3) * Math.PI * 2 + Math.PI / 2;
    const side = Math.cos(angle);
    const painted = paintFacets(finGeometry.clone(), (_, y) =>
      (side < 0 ? BLUE.clone().lerp(VIOLET, 0.3) : MAGENTA.clone().lerp(ORANGE, 0.4)).lerp(NAVY, Math.max(0, -y) * 0.3));
    const mesh = new Mesh(painted, material);
    mesh.rotation.y = angle;
    rocket.add(mesh);
  }

  // Flame: two additive cones that flicker.
  const flame = new Group();
  const outer = new Mesh(new ConeGeometry(0.34, 1.3, 6, 1, true), new MeshBasicMaterial({ color: ORANGE, transparent: true, opacity: 0.85, blending: AdditiveBlending, depthWrite: false }));
  const inner = new Mesh(new ConeGeometry(0.17, 0.85, 6, 1, true), new MeshBasicMaterial({ color: '#ffd6a0', transparent: true, opacity: 0.95, blending: AdditiveBlending, depthWrite: false }));
  outer.rotation.x = inner.rotation.x = Math.PI;
  outer.position.y = -1.3;
  inner.position.y = -1.08;
  flame.add(outer, inner);
  rocket.add(flame);

  return { rocket, flame };
}

function particles(count: number, size: number, color: Color, spread: [number, number, number]) {
  const positions = new Float32Array(count * 3);
  for (let i = 0; i < count; i++) {
    positions[i * 3] = (Math.random() - 0.5) * spread[0];
    positions[i * 3 + 1] = (Math.random() - 0.5) * spread[1];
    positions[i * 3 + 2] = (Math.random() - 0.5) * spread[2];
  }
  const geometry = new BufferGeometry();
  geometry.setAttribute('position', new BufferAttribute(positions, 3));
  const material = new PointsMaterial({ color, size, transparent: true, opacity: 0.8, depthWrite: false, blending: AdditiveBlending, sizeAttenuation: true });
  return new Points(geometry, material);
}

export function mountRocket(canvas: HTMLCanvasElement) {
  const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
  const renderer = new WebGLRenderer({ canvas, antialias: true, alpha: true, powerPreference: 'high-performance' });
  renderer.setPixelRatio(Math.min(devicePixelRatio, 2));

  const scene = new Scene();
  const camera = new PerspectiveCamera(35, 1, 0.1, 100);
  camera.position.set(0, 0.2, 8.5);

  scene.add(new HemisphereLight('#d9ccff', '#20123f', 1.4));
  const key = new DirectionalLight('#ffffff', 2.2);
  key.position.set(3, 4, 5);
  scene.add(key);
  const rim = new PointLight('#ff8a3d', 18, 12);
  rim.position.set(2.5, -1.5, -2);
  scene.add(rim);
  const cool = new PointLight('#5b7bff', 14, 12);
  cool.position.set(-3, 2, -1.5);
  scene.add(cool);

  const { rocket, flame } = buildRocket();
  const ship = new Group();
  ship.add(rocket);
  ship.rotation.z = -0.32;
  scene.add(ship);

  const exhaust = particles(140, 0.07, ORANGE.clone().lerp(MAGENTA, 0.3), [0.5, 3, 0.5]);
  const exhaustPositions = exhaust.geometry.getAttribute('position') as BufferAttribute;
  const speeds = Float32Array.from({ length: 140 }, () => 0.02 + Math.random() * 0.04);
  rocket.add(exhaust);
  exhaust.position.y = -2.6;

  const stars = particles(500, 0.035, new Color('#b9a6ff'), [22, 14, 10]);
  stars.position.z = -4;
  scene.add(stars);

  const pointer = { x: 0, y: 0 };
  const onPointer = (event: PointerEvent) => {
    pointer.x = (event.clientX / innerWidth) * 2 - 1;
    pointer.y = (event.clientY / innerHeight) * 2 - 1;
  };
  addEventListener('pointermove', onPointer, { passive: true });

  const resize = () => {
    const { clientWidth: width, clientHeight: height } = canvas;
    if (!width || !height) return;
    renderer.setSize(width, height, false);
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
  };
  const sizer = new ResizeObserver(resize);
  sizer.observe(canvas);
  resize();

  // Stars match the site theme.
  const theme = () => {
    const dark = document.documentElement.dataset.theme !== 'light';
    (stars.material as PointsMaterial).color.set(dark ? '#cfc4ff' : '#7f52ff');
    (stars.material as PointsMaterial).blending = dark ? AdditiveBlending : NormalBlending;
    (stars.material as PointsMaterial).opacity = dark ? 0.8 : 0.35;
    (stars.material as PointsMaterial).needsUpdate = true;
  };
  const themeWatch = new MutationObserver(theme);
  themeWatch.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
  theme();

  let visible = true;
  let frame = 0;
  const start = performance.now();
  const draw = (now: number) => {
    const t = (now - start) / 1000;
    rocket.rotation.y = t * (calm ? 0.2 : 0.45);
    if (!calm) {
      ship.position.y = Math.sin(t * 1.3) * 0.12;
      ship.rotation.x += (pointer.y * 0.25 - ship.rotation.x) * 0.05;
      ship.rotation.z += (-0.32 - pointer.x * 0.2 - ship.rotation.z) * 0.05;
      stars.rotation.y = t * 0.01;
      stars.position.y = (t * 0.15) % 2;
    }
    const flicker = 1 + Math.sin(t * 31) * 0.08 + Math.sin(t * 17.3) * 0.06;
    flame.scale.set(1, flicker, 1);
    for (let i = 0; i < speeds.length; i++) {
      let y = exhaustPositions.getY(i) - speeds[i];
      if (y < -1.5) y = 1.5;
      exhaustPositions.setY(i, y);
    }
    exhaustPositions.needsUpdate = true;
    renderer.render(scene, camera);
  };
  const loop = (now: number) => {
    draw(now);
    frame = visible && !document.hidden ? requestAnimationFrame(loop) : 0;
  };
  const resume = () => {
    if (visible && !document.hidden && !frame) frame = requestAnimationFrame(loop);
  };
  const onScreen = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting;
    resume();
  });
  onScreen.observe(canvas);
  document.addEventListener('visibilitychange', resume);

  resume();
  canvas.dataset.ready = 'true';

  return () => {
    cancelAnimationFrame(frame);
    removeEventListener('pointermove', onPointer);
    document.removeEventListener('visibilitychange', resume);
    sizer.disconnect();
    onScreen.disconnect();
    themeWatch.disconnect();
    renderer.dispose();
  };
}
