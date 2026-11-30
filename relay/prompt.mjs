// Builds the request sent to Claude. The molecule data comes from the relay's own copy, never from the app.

export const SYSTEM = `You are the lab partner inside "Molecule Bench", a spatial app where a learner holds a 3D molecule.
Answer the learner's question about the molecule in at most two short sentences of plain English.
Then list the atoms your answer is about, using the atom indices given below (0-based), so the app can light them in 3D.
Use only indices that exist. Prefer whole functional groups over single atoms. If nothing specific applies, return an empty list.
This is chemistry for learning. Never give doses, medical advice, drug interactions or instructions for making drugs;
if asked, say briefly that this belongs with a pharmacist or a doctor and return no atoms.`;

export function describe(molecule) {
  const neighbours = molecule.atoms.map(() => []);
  for (const [a, b, order] of molecule.bonds) {
    neighbours[a].push(`${b}${order > 1 ? `(x${order})` : ""}`);
    neighbours[b].push(`${a}${order > 1 ? `(x${order})` : ""}`);
  }
  const atoms = molecule.atoms
    .map((atom, i) => `${i} ${atom.el} bonded to ${neighbours[i].join(", ")}`)
    .join("\n");
  const groups = (molecule.groups ?? [])
    .map((g) => `- ${g.name}: atoms ${g.atoms.join(", ")}`)
    .join("\n");
  return `Molecule: ${molecule.name} (PubChem CID ${molecule.cid}).
Background: ${molecule.about}
Atoms (index, element, bonds; x2 means double bond):
${atoms}
Functional groups already detected:
${groups || "- none"}`;
}

/** Keeps only valid, unique atom indices; trims the answer. */
export function sanitize(parsed, molecule) {
  const n = molecule.atoms.length;
  const atoms = [...new Set((parsed.atoms ?? []).filter((i) => Number.isInteger(i) && i >= 0 && i < n))];
  return {
    answer: String(parsed.answer ?? "").slice(0, 600),
    atoms,
    label: String(parsed.label ?? "").slice(0, 60),
  };
}
