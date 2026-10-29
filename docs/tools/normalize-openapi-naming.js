// Convert OpenAPI schema property names to snake_case so the contract matches
// the actual JSON produced by Jackson (spring.jackson.property-naming-strategy: SNAKE_CASE).
// Only schema property keys and required[] entries are changed; schema names and $refs stay intact.
const fs = require('fs')

const file = process.argv[2]
if (!file) {
  console.error('usage: node normalize-openapi-naming.js <openapi.json>')
  process.exit(2)
}

function snake(value) {
  return value
    .replace(/([a-z0-9])([A-Z])/g, '$1_$2')
    .replace(/([A-Z]+)([A-Z][a-z])/g, '$1_$2')
    .replace(/__+/g, '_')
    .toLowerCase()
}

function walk(node) {
  if (Array.isArray(node)) {
    node.forEach(walk)
    return
  }
  if (!node || typeof node !== 'object') return

  if (node.properties && typeof node.properties === 'object' && !Array.isArray(node.properties)) {
    const properties = {}
    for (const [key, value] of Object.entries(node.properties)) {
      properties[snake(key)] = value
      walk(value)
    }
    node.properties = properties
  }
  if (Array.isArray(node.required)) {
    node.required = node.required.map(snake)
  }
  for (const [key, value] of Object.entries(node)) {
    if (key !== 'properties' && key !== 'required') walk(value)
  }
}

const root = JSON.parse(fs.readFileSync(file, 'utf8').replace(/^\uFEFF/, ''))
if (root.components && root.components.schemas) walk(root.components.schemas)
fs.writeFileSync(file, JSON.stringify(root, null, 2), 'utf8')
console.log(`normalized ${file}`)
