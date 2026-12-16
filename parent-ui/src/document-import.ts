export function parseQuestionText(text:string):any[]{
 const normalized=text.replace(/\r/g,'').replace(/^\uFEFF/,'').trim();
 if(!normalized)throw new Error('No extractable text in this document; for scanned PDFs, run OCR first.');
 const chunks=normalized.split(/\n(?=\s*(?:\d+[.、．)]|【\d+】)\s*)/).filter(Boolean);
 const questions:any[]=[];const failures:number[]=[];
 chunks.forEach((chunk,index)=>{
  const answer=chunk.match(/(?:^|\n)\s*(?:参考答案|正确答案|答案|answer|correct answer|answers|key)\s*[:：]\s*([^\n]+)/i);
  if(!answer){failures.push(index+1);return;}
  const body=chunk.slice(0,answer.index).replace(/^\s*(?:\d+[.、．)]|【\d+】)\s*/,'').trim();
  const tip=chunk.match(/(?:^|\n)\s*(?:解析|解答|explanation|analysis|solution)\s*[:：]\s*([\s\S]*)/i);
  const pattern=/(?:^|\n|\s{1,})([A-H])[.、．:：)]\s*/g;
  const matches=[...body.matchAll(pattern)];
  const raw=answer[1].trim();
  const q:any={q:body,difficulty:2,tip:tip?.[1].trim()||''};
  if(matches.length>=2){
   q.q=body.slice(0,matches[0].index).trim();
   q.a=matches.map((m,i)=>body.slice((m.index||0)+m[0].length,matches[i+1]?.index??body.length).trim());
   const letters=raw.toUpperCase().replace(/[\s,，、;；]/g,'');
   if(!/^[A-H]+$/.test(letters)){failures.push(index+1);return;}
   const indices=[...new Set(letters.split('').map(letter=>matches.findIndex(m=>m[1]===letter)))];
   if(indices.some(i=>i<0)){failures.push(index+1);return;}
   q.type=indices.length>1?'multiple':'single';
   if(q.type==='multiple')q.correctIndices=indices;else q.k=indices[0];
  }else if(['正确','错误','对','错','√','×','true','false','t','f','yes','no','correct','incorrect'].includes(raw.toLowerCase())){
   q.type='boolean';q.a=['Correct','Incorrect'];q.k=['正确','对','√','true','t','yes','correct'].includes(raw.toLowerCase())?0:1;
  }else {q.type='text';q.answers=raw.split(/[|｜]/).map(s=>s.trim()).filter(Boolean);}
  if(!q.q){failures.push(index+1);return;}questions.push(q);
 });
 if(failures.length)throw new Error(`Could not parse section(s) ${failures.slice(0,5).join(', ')}. Format each question as "1. question", options as A./B., then "Answer: A" (multiple choice AB, fill-in the answer directly) and "Explanation: …". Edit the text and parse again.`);
 if(!questions.length)throw new Error('No questions found; check the document format.');
 return questions;
}

/** 兼容老版本 Android WebView（Chrome < 76 缺少 Blob.text / arrayBuffer） */
export function readFileText(file:File):Promise<string>{
 if(typeof file.text==='function')return file.text();
 return new Promise((resolve,reject)=>{
  const reader=new FileReader();
  reader.onload=()=>resolve(typeof reader.result==='string'?reader.result:'');
  reader.onerror=()=>reject(new Error('Failed to read the file. Please try again'));
  reader.readAsText(file);
 });
}

export function readFileArrayBuffer(file:File):Promise<ArrayBuffer>{
 if(typeof file.arrayBuffer==='function')return file.arrayBuffer();
 return new Promise((resolve,reject)=>{
  const reader=new FileReader();
  reader.onload=()=>resolve(reader.result instanceof ArrayBuffer?reader.result:new ArrayBuffer(0));
  reader.onerror=()=>reject(new Error('Failed to read the file. Please try again'));
  reader.readAsArrayBuffer(file);
 });
}

export async function extractDocument(file:File):Promise<string>{
 const extension=file.name.split('.').pop()?.toLowerCase();
 if(extension==='doc'){
  throw new Error('Legacy .doc is not supported. Save it as .docx or PDF in Word / WPS first, or paste the question text directly.');
 }
 if(extension==='docx'){
  const mammoth=await import('mammoth/mammoth.browser');
  const result=await mammoth.extractRawText({arrayBuffer:await readFileArrayBuffer(file)});
  return result.value;
 }
 if(extension==='pdf'){
  const pdf=await import('pdfjs-dist');
  const worker=await import('pdfjs-dist/build/pdf.worker.min.mjs?url');
  pdf.GlobalWorkerOptions.workerSrc=worker.default;
  const document=await pdf.getDocument({data:new Uint8Array(await readFileArrayBuffer(file)),isEvalSupported:false}).promise;
  try{
   if(document.numPages>150)throw new Error('The document exceeds 150 pages; please split it and import in parts.');
   const pages:string[]=[];
   for(let page=1;page<=document.numPages;page++){
    const content=await(await document.getPage(page)).getTextContent();
    pages.push(content.items.map((item:any)=>item.str+(item.hasEOL?'\n':' ')).join(''));
   }
   return pages.join('\n');
  }finally{await document.destroy();}
 }
 return (await readFileText(file)).replace(/^\uFEFF/,'');
}
