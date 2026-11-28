import { argbFromHex, hexFromArgb, Hct, SchemeFidelity, MaterialDynamicColors as M, Blend, TonalPalette } from '@material/material-color-utilities';
const SEED = '#3B5BDB';
const seed = argbFromHex(SEED);
const roles = ['primary','onPrimary','primaryContainer','onPrimaryContainer','inversePrimary','secondary','onSecondary','secondaryContainer','onSecondaryContainer','tertiary','onTertiary','tertiaryContainer','onTertiaryContainer','background','onBackground','surface','onSurface','surfaceVariant','onSurfaceVariant','surfaceTint','inverseSurface','inverseOnSurface','error','onError','errorContainer','onErrorContainer','outline','outlineVariant','scrim','surfaceBright','surfaceContainer','surfaceContainerHigh','surfaceContainerHighest','surfaceContainerLow','surfaceContainerLowest','surfaceDim'];
const c = h => `Color(0xFF${h.slice(1).toUpperCase()})`;
let kt = `package io.github.jack4b.shield.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// WYGENEROWANE z @material/material-color-utilities (SchemeFidelity, seed ${SEED}).
// Nie edytuj ręcznie — patrz docs/design-system.md, sekcja „Generowanie palety”.

`;
for (const dark of [true,false]) {
  const s = new SchemeFidelity(Hct.fromInt(seed), dark, 0);
  kt += `internal val Shield${dark?'Dark':'Light'}Colors = ${dark?'dark':'light'}ColorScheme(\n`;
  for (const r of roles) { const dc = M[r === 'surfaceTint' ? 'surfaceTint' : r]; if (!dc) continue; kt += `    ${r} = ${c(hexFromArgb(dc.getArgb(s)))},\n`; }
  kt += `)\n\n`;
}
// Statusy: zieleń i bursztyn harmonizowane z marką; czerwień i szary bez zmian (czytelność ostrzeżenia).
const statuses = { safe:['#2E9E5B',true], suspicious:['#E0A100',true], danger:['#E5484D',false], unknown:['#6B7A90',true] };
let st = '';
for (const dark of [true,false]) {
  st += `internal val ${dark?'Dark':'Light'}StatusColors = StatusColors(\n`;
  for (const [k,[hex,harm]] of Object.entries(statuses)) {
    const base = harm ? Blend.harmonize(argbFromHex(hex), seed) : argbFromHex(hex);
    const p = TonalPalette.fromInt(base);
    // Kontenery stonowane (ograniczona chroma) — jak tonalne kontenery M3; tekst/ikony w pełnym nasyceniu.
    const hct = Hct.fromInt(base);
    const soft = TonalPalette.fromHueAndChroma(hct.hue, Math.min(hct.chroma, k === "danger" ? (dark ? 56 : 36) : (dark ? 28 : 20)));
    const [fg, bg, on] = dark ? [80,30,90] : [40,92,10];
    st += `    ${k} = StatusColor(content = ${c(hexFromArgb(p.tone(fg)))}, container = ${c(hexFromArgb(soft.tone(bg)))}, onContainer = ${c(hexFromArgb(soft.tone(on)))}),\n`;
  }
  st += `)\n\n`;
}
console.log(kt + '//STATUS\n' + st);
