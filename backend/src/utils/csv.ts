/**
 * A field read by a spreadsheet app as a formula (leading =, +, -, @, or a
 * tab/CR that can hide one after whitespace-trimming) gets a leading
 * apostrophe, which every major spreadsheet app renders as plain text
 * instead of evaluating. Guards every CSV export that goes through this
 * helper against formula injection.
 */
function neutralizeFormula(value: string): string {
  return /^[=+\-@\t\r]/.test(value) ? `'${value}` : value;
}

export function escapeCsvField(value: unknown): string {
  if (value === null || value === undefined) return '';
  const str = neutralizeFormula(String(value));
  if (str.includes(',') || str.includes('"') || str.includes('\n') || str.includes('\r')) {
    return `"${str.replace(/"/g, '""')}"`;
  }
  return str;
}

export function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let inQuotes = false;
  let i = 0;

  const endField = () => {
    row.push(field);
    field = '';
  };

  const endRow = () => {
    endField();
    rows.push(row);
    row = [];
  };

  while (i < text.length) {
    const ch = text[i];
    const next = text[i + 1];

    if (inQuotes) {
      if (ch === '"') {
        if (next === '"') {
          field += '"';
          i += 2;
          continue;
        }
        inQuotes = false;
        i += 1;
        continue;
      }
      field += ch;
      i += 1;
      continue;
    }

    if (ch === '"' && field === '') {
      inQuotes = true;
      i += 1;
      continue;
    }

    if (ch === ',') {
      endField();
      i += 1;
      continue;
    }

    if (ch === '\r' || ch === '\n') {
      if (ch === '\r' && next === '\n') {
        i += 1;
      }
      endRow();
      i += 1;
      continue;
    }

    field += ch;
    i += 1;
  }

  // Flush the final field/row when input does not end with a newline.
  if (field !== '' || row.length > 0) {
    endRow();
  }

  return rows.filter((r) => !(r.length === 1 && (r[0] ?? '').trim() === ''));
}
