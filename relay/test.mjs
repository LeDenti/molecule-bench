// Offline checks of the prompt builder and the answer sanitizer (no API call, no key needed).
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe as describeMolecule, sanitize } from "./prompt.mjs";

const data = JSON.parse(readFileSync(new URL("./molecules.json", import.meta.url)));
const aspirin = data.molecules.find((m) => m.id === "aspirin");
const text = describeMolecule(aspirin);
assert.match(text, /Aspirin/);
assert.match(text, /Carboxylic acid: atoms/);
assert.equal(text.split("\n").filter((l) => /^\d+ [A-Z]/.test(l)).length, aspirin.atoms.length);

const clean = sanitize({ answer: "x".repeat(900), atoms: [0, 3, 3, -1, 99, 2.5, 20], label: "acid" }, aspirin);
assert.deepEqual(clean.atoms, [0, 3, 20]);
assert.equal(clean.answer.length, 600);
console.log(`ok: ${data.molecules.length} molecules, aspirin prompt ${text.length} chars, sanitizer drops bad indices`);
