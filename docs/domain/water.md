# Water

[Documentation index](../index.md). Paths in code spans are relative to the repository root unless scoped explicitly.

## Water Lab (1.15.0)

- Spec `docs/superpowers/specs/2026-12-28-water-lab.md`, chemistry review `docs/superpowers/specs` findings summarised there; schema `water-profile.schema.json`, journal `waterSnapshot`, export `water[]`; vectors `water-base.json`, `water-blend.json`, `water-brew.json`, `water-profile.json`, `water-units.json` (web `lib/water*.ts`, Android `domain/WaterLab.kt`).
- Salts go through one table: MgSO4·7H2O and CaCl2·2H2O (hardness), NaHCO3 and KHCO3 (alkalinity). Dihydrate CaCl2 only (anhydrous is a different salt, ~32 % more calcium). One concentrate bottle per salt; never premix calcium with bicarbonate. A new salt needs a chemistry review first.
- Base water: `prepareWater` maximizes source mass subject to nonnegative stocks and distilled top-up (finished mass `1000·L` g); dilute before refusing a target. Weak stocks, saturated bases and already-matching sources remain feasible whenever mass balance permits; impossible targets still return `concentrateFull`. Labels: GH = 2.4973·Ca + 4.1179·Mg, KH = 0.82016·HCO3 (mg/L).
- Blends: finished batch and A round half-up to 0.1 g below 1 L, whole grams otherwise; B is the remaining weighable mass. GH/KH and status use these shown masses, with ±1 ppm target tolerance per axis; the least-squares fraction and per-axis ratios remain theoretical.
- Stock instructions dissolve salt and top up to the finished mass (1000 g for a nominal 1 L bottle). Scale levels describe resolution (10 divisions), never guaranteed accuracy. A conductivity meter estimates TDS; dried residue at 180 °C is a laboratory TDS method. Neither determines GH/KH.
- Input water must be drinking-quality: Dial does not judge potability or make industrial demineralised water safe with minerals. Zero-mineral top-up says distilled; RO may retain minerals and must be entered as a measured source.
- No machine targets ship; the optional machine spec check is arithmetic only and points to the manufacturer's documentation.
