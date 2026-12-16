const fs=require('fs');
const b={children:[],append(x){this.children.push(x)}},output={};
global.document={querySelector:q=>q==='#buttons'?b:output,createElement:()=>({setAttribute(){}})};
const html=fs.readFileSync(process.argv[2],'utf8');
eval(html.split('<script>')[1].split('</script>')[0]);
if (b.children.length!==6||html.match(/<details>/g).length!==10)throw Error();
for(const button of b.children){
 button.onclick();
 if((output.innerHTML.match(/class="plot"/g)||[]).length!==8||/NaN|undefined/.test(output.innerHTML))throw Error();
 console.log(button.textContent+' OK')
}
