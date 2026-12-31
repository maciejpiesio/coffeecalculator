// The JSON Schema subset documented in shared/schema/README.md, and nothing more: any other keyword is an error,
// so a schema cannot rely on a rule nothing checks. schema.test.ts checks every shipped and written file with it;
// the apps use it where a contract says "the schema first" (validWaterProfile).
export const KEYWORDS = new Set(['$schema', '$id', '$comment', '$defs', '$ref', 'title', 'description', 'type', 'properties', 'required',
  'additionalProperties', 'items', 'enum', 'const', 'anyOf', 'minimum', 'maximum', 'exclusiveMinimum', 'minItems', 'maxItems', 'minLength', 'pattern']);

function typeOf(v: unknown) {
  if (v === null) return 'null';
  if (Array.isArray(v)) return 'array';
  if (typeof v === 'number') return Number.isInteger(v) ? 'integer' : 'number';
  return typeof v;
}

/** A validator over a set of schema files (file name → schema). Errors are "path: message"; empty when the value matches. */
export function makeValidator(schemas: Record<string, any>) {
  function resolve(ref: string, file: string): [any, string] {
    const [path, pointer] = ref.split('#');
    const target = path || file;
    let node = schemas[target];
    if (!node) throw Error('unknown schema ' + target);
    for (const part of (pointer ?? '').split('/').filter(Boolean)) node = node[part];
    if (!node) throw Error('bad $ref ' + ref + ' in ' + file);
    return [node, target];
  }
  function validate(schema: any, value: unknown, file: string, path = '$'): string[] {
    for (const k of Object.keys(schema)) if (!KEYWORDS.has(k)) return [`${file}: unsupported keyword ${k}`];
    if (schema.$ref) { const [s, f] = resolve(schema.$ref, file); const e = validate(s, value, f, path); if (e.length) return e; }
    const errs: string[] = [];
    const t = typeOf(value);
    if (schema.type) {
      const types = [schema.type].flat();
      if (!types.includes(t) && !(t === 'integer' && types.includes('number'))) return [`${path}: expected ${types.join('|')}, got ${t}`];
    }
    if ('const' in schema && value !== schema.const) errs.push(`${path}: expected ${JSON.stringify(schema.const)}`);
    if (schema.enum && !schema.enum.includes(value)) errs.push(`${path}: not one of ${JSON.stringify(schema.enum)}`);
    if (schema.anyOf && !schema.anyOf.some((s: any) => validate(s, value, file, path).length === 0)) errs.push(`${path}: matches no anyOf branch`);
    if (typeof value === 'number') {
      if (schema.minimum != null && !(value >= schema.minimum)) errs.push(`${path}: below ${schema.minimum}`);
      if (schema.maximum != null && !(value <= schema.maximum)) errs.push(`${path}: above ${schema.maximum}`);
      if (schema.exclusiveMinimum != null && !(value > schema.exclusiveMinimum)) errs.push(`${path}: not above ${schema.exclusiveMinimum}`);
    }
    if (typeof value === 'string') {
      if (schema.minLength != null && value.length < schema.minLength) errs.push(`${path}: shorter than ${schema.minLength}`);
      if (schema.pattern && !new RegExp(schema.pattern, 'u').test(value)) errs.push(`${path}: does not match ${schema.pattern}`);
    }
    if (Array.isArray(value)) {
      if (schema.minItems != null && value.length < schema.minItems) errs.push(`${path}: fewer than ${schema.minItems} items`);
      if (schema.maxItems != null && value.length > schema.maxItems) errs.push(`${path}: more than ${schema.maxItems} items`);
      if (schema.items) value.forEach((v, i) => errs.push(...validate(schema.items, v, file, `${path}[${i}]`)));
    }
    if (t === 'object') {
      const o = value as Record<string, unknown>;
      for (const k of schema.required ?? []) if (!(k in o)) errs.push(`${path}.${k}: required`);
      for (const [k, v] of Object.entries(o)) {
        if (schema.properties?.[k]) errs.push(...validate(schema.properties[k], v, file, `${path}.${k}`));
        else if (schema.additionalProperties === false) errs.push(`${path}.${k}: unknown field`);
      }
    }
    return errs;
  }
  return Object.assign(validate, { resolve });
}
