# Languages

One file per language, named the way the game names it (`pt_BR.lang`). `en_US.lang` is the main one and has every line.

- **Change a text:** edit the line here, never in `packs/`, then run `python3 tools/build_extra.py`.
- **Add a language:** copy `en_US.lang` to, say, `fr_FR.lang` and translate what is after each `=`. The build picks the
  file up by itself. Lines left out are shown in English, so a half-done language is fine.
- `%s` stands for a number or a name: keep as many as the English line has.
- Translate the meaning, not the words. A label in the Bubie's own menu does not need "its": `Inventario`, not
  `Itens dele`. Use the words the game itself uses in that language (chest, cobblestone, inventory...).
- Many places are small. `tools/check_ui.sh` measures every text in every language and names the ones that do not fit.
- The widths of Latin letters are measured; Cyrillic, Japanese and Chinese ones are estimates, still to be seen in the game.
- French, German, Italian, Indonesian, Russian, Japanese and Chinese have not been read by a native speaker yet.
- `pt_PT` and `es_MX` use `pt_BR` and `es_ES` until they get files of their own.
