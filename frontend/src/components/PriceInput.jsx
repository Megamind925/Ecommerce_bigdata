import { useLayoutEffect, useRef } from "react";

function displayPrice(value) {
  const [integer, fraction] = value.split(".");
  return integer.replace(/\B(?=(\d{3})+(?!\d))/g, ".")
    + (fraction === undefined ? "" : `,${fraction}`);
}

function pasteValue(text) {
  const compact = text.trim().replace(/\s/g, "");
  // Accept plain decimal values as well as Vietnamese grouped prices.
  if (/^-?\d+(?:\.\d{1,2})?$/.test(compact)) return compact.replace(".", ",");
  if (/^-?\d+(?:,\d*)?$/.test(compact) || /^-?\d{1,3}(?:\.\d{3})+(?:,\d*)?$/.test(compact))
    return compact.replace(/\./g, "");
  return null;
}

export default function PriceInput({ value, onValueChange, ...props }) {
  const input = useRef(null);
  const selection = useRef(null);
  const displayed = displayPrice(value);

  useLayoutEffect(() => {
    if (selection.current === null || document.activeElement !== input.current) return;
    let index = 0;
    let remaining = selection.current;
    while (index < displayed.length && remaining > 0) {
      if (displayed[index] !== ".") remaining--;
      index++;
    }
    input.current.setSelectionRange(index, index);
    selection.current = null;
  });

  function update(text, caret) {
    let raw = text.replace(/\./g, "").replace(",", ".");
    if (!/^-?\d*(?:\.\d*)?$/.test(raw)) return;
    let offset = text.slice(0, caret).replace(/\./g, "").length;
    if (raw.startsWith(".") || raw.startsWith("-.")) {
      raw = raw.replace(".", "0.");
      offset++;
    }
    selection.current = offset;
    onValueChange(raw);
  }

  function insert(text) {
    const element = input.current;
    const start = element.selectionStart ?? displayed.length;
    const end = element.selectionEnd ?? start;
    update(displayed.slice(0, start) + text + displayed.slice(end), start + text.length);
  }

  return <input
    {...props}
    ref={input}
    type="text"
    inputMode="decimal"
    autoComplete="off"
    value={displayed}
    onChange={event => {
      const text = event.target.value;
      const caret = event.target.selectionStart ?? text.length;
      // Some mobile keyboards insert the decimal point without a keydown event.
      const next = event.nativeEvent.data === "."
        ? text.slice(0, caret - 1) + "," + text.slice(caret) : text;
      update(next, caret);
    }}
    onKeyDown={event => {
      const { selectionStart: start, selectionEnd: end } = event.currentTarget;
      if (event.ctrlKey || event.metaKey || event.altKey) return;
      if (event.key === ".") { event.preventDefault(); insert(","); }
      else if (start === end && event.key === "Backspace" && displayed[start - 1] === ".") {
        event.preventDefault(); event.currentTarget.setSelectionRange(start - 1, start - 1);
      } else if (start === end && event.key === "Delete" && displayed[start] === ".") {
        event.preventDefault(); event.currentTarget.setSelectionRange(start + 1, start + 1);
      }
    }}
    onPaste={event => {
      const pasted = pasteValue(event.clipboardData.getData("text"));
      event.preventDefault();
      if (pasted !== null) insert(pasted);
    }}
  />;
}
