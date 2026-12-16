const fs=require('fs'),assert=require('assert'),target={options:[],append(o){this.options.push(o);if(!this.value)this.value=o.value}},chart={};
global.document={getElementById:id=>id==='target'?target:chart,createElement:()=>({})};
eval(fs.readFileSync('null-report.html','utf8').split('<script>')[1].split('</script>')[0]);
assert.equal(target.options.length,21);
for(const o of target.options){
    target.value=o.value;
    target.onchange();
    assert([4,6,8].includes((chart.innerHTML.match(/class="track"/g)||[]).length));
    assert(!/NaN|undefined|Infinity/.test(chart.innerHTML));
}
console.log('All 21 round charts passed')
