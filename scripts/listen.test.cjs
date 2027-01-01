const assert = require("node:assert/strict");
const article = require("../app/src/main/assets/media-bridge/listen.js");
const paragraph = (innerText, extra = {}) => ({
  innerText, getClientRects: () => [1], closest: () => null, querySelector: () => null, ...extra
});
const doc = (...paragraphs) => ({
  querySelector: () => null, querySelectorAll: () => paragraphs,
  defaultView: { getComputedStyle: p => ({visibility: p.visibility || "visible"}) }
});
assert.equal(article(doc(paragraph("Title"), paragraph("nav", {closest:()=>true}),
  paragraph("hidden", {visibility:"hidden"}), paragraph("body"),
  paragraph("duplicate parent", {querySelector:()=>true}),
  paragraph("off", {getClientRects:()=>[]}))), "Title\n\nbody");
assert.equal(article(doc(paragraph("x".repeat(50000)))), "x".repeat(30000));
assert.equal(article(doc()), "");
console.log("Listen extraction fixtures passed");
