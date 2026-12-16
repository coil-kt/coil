const fs=require('fs'),buttons={children:[],append(b){this.children.push(b)}},panel={};
global.document={querySelector:k=>k==='#buttons'?buttons:panel,createElement:()=>({setAttribute(){}})};
const html=fs.readFileSync(process.argv[2],'utf8');
eval(html.split('<script>')[1].split('</script>')[0]);
if(buttons.children.length!==11)throw Error();
for (const button of buttons.children){button.onclick();if((panel.innerHTML.match(/class="track"/g)||[]).length!=8||/NaN|undefined/.test(panel.innerHTML))throw Error(button.textContent)}
console.log('All 11 charts passed');
