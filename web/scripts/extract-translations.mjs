import fs from 'node:fs';
const text=fs.readFileSync(new URL('../../app/src/main/java/dev/folio/ui/Language.kt',import.meta.url),'utf8');
const quoted=/"(?:\\.|[^"\\])*"/g;
const result={};
for(const m of text.matchAll(/("(?:\\.|[^"\\])*")\s+to\s+labels\(/g)){
  const words=[...text.slice(m.index+m[0].length).matchAll(quoted)].slice(0,7);
  try{result[JSON.parse(m[1])]=Object.fromEntries(['ru','es','de','fr','pt','ja','zh'].map((l,i)=>[l,JSON.parse(words[i][0])]))}catch{}
}
fs.writeFileSync(new URL('../translations.json',import.meta.url),JSON.stringify(result,null,2));
console.log(Object.keys(result).length,'labels');
