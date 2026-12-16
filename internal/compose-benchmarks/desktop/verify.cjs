const fs=require('fs'), assert=require('assert');
const html=fs.readFileSync('report.html','utf8');
const els=Object.fromEntries(['cases','metrics','detail','info'].map(k=>[k,{children:[],append(b){this.children.push(b)}}]));
global.document={getElementById:k=>els[k],createElement:()=>({setAttribute(){}})};
eval(html.split('<script>')[1].split('</script>')[0]);
assert.strictEqual(els.cases.children.length,9);
assert.strictEqual(els.metrics.children.length,4);
for(const c of els.cases.children){
 c.onclick();
 for(const m of els.metrics.children){
  m.onclick();
  assert.strictEqual((els.detail.innerHTML.match(/class="track"/g)||[]).length,8);
  assert(!/undefined|NaN|Infinity/.test(els.detail.innerHTML + els.info.textContent));
  assert(els.info.textContent.includes(c.textContent) && els.info.textContent.includes(m.textContent))
 }
}
console.log("All 36 workload and metric charts passed");
