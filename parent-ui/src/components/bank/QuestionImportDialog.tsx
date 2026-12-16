import { t } from '@/i18n';
import {useEffect,useRef,useState} from 'react';
import {useMutation,useQueryClient} from '@tanstack/react-query';
import {Upload} from 'lucide-react';
import {toast} from 'sonner';
import {Button} from '@/components/ui/button';
import {Dialog,DialogContent,DialogDescription,DialogFooter,DialogHeader,DialogTitle} from '@/components/ui/dialog';
import {FieldDescription,FieldGroup} from '@/components/ui/field';
import {Input} from '@/components/ui/input';
import {Textarea} from '@/components/ui/textarea';
import {Toolbar,ToolbarGroup} from '@/components/ui/toolbar';
import {api} from '@/api';
import {copyText} from '@/lib/clipboard';
import {extractDocument,parseQuestionText} from '@/document-import';
import {browserFileDropAvailable,singleFileDrop} from '@/file-drop';
import {normalizeBank,parseBankJson} from '@/question-import';
import {Field} from './shared';
import type {BankMeta} from './QuestionFilters';

/**
 * TV学堂：生成给豆包 / ChatGPT 等任意 AI 的出题提示词。
 * 要求 AI 输出严格 JSON，字段名兼容本 APP 的导入解析器（q/a/k/tip）。
 */
function buildQuestionPrompt(subject?: string, level?: string): string {
  const subjectLine = subject?.trim() ? `Subject: ${subject.trim()}` : 'Subject: English Language Arts / Mathematics (your choice)';
  const levelLine = level?.trim() ? `Grade: ${level.trim()}` : 'Grade: Grades 1-6 (your choice; label every question)';
  return `Please create a set of practice questions for children, to be imported into a family learning app called "TVXueTang". ${subjectLine}. ${levelLine}.

Requirements:
1. 20 questions in total, all four-option single-choice questions, moderately difficult and suitable for children at that grade.
2. Output only one JSON object, with no explanatory text and no Markdown code fences.
3. The JSON format must be exactly as follows:
{
  "name": "Bank name (e.g. Grade 3 Math)",
  "description": "One-sentence description",
  "items": [
    {
      "type": "single",
      "q": "Question text",
      "a": ["Option A", "Option B", "Option C", "Option D"],
      "k": index of the correct option (0-based; 0 = option A, 1 = B, and so on; integer only),
      "tip": "Explanation shown after a wrong answer, in words a child can understand",
      "subject": "Subject",
      "level": "Grade, e.g. Grade 3"
    }
  ]
}
4. k must be an integer from 0 to 3, matching the position of the correct answer in the a array.
5. Write all questions, options and explanations in English, aligned with the US Common Core State Standards or the UK National Curriculum for that grade. Content must be accurate, positive and unambiguous.
6. Cover 20 different skills or knowledge points; do not repeat questions.

Now output this JSON directly:`;
}

/** 导入题库：JSON / Word / PDF / 纯文本，导入成功后刷新题库页 */
export default function QuestionImportDialog({open,onOpenChange,meta,onImported}:{
 open:boolean;
 onOpenChange:(open:boolean)=>void;
 meta:BankMeta;
 onImported:(message:string)=>void;
}){
 const client=useQueryClient();
 const [importBank,setImportBank]=useState('Default bank');
 const [importSubject,setImportSubject]=useState('');
 const [importLevel,setImportLevel]=useState('');
 const [text,setText]=useState('');
 const [fileName,setFileName]=useState('');
 const [documentBusy,setDocumentBusy]=useState(false);
 const [parsedCount,setParsedCount]=useState<number|null>(null);
 const [promptFallback,setPromptFallback]=useState('');
 const file=useRef<HTMLInputElement>(null);
 // 每次打开都从空白开始，避免上次粘的 JSON 被重复导入
 useEffect(()=>{if(open){setText('');setFileName('');setParsedCount(null);}},[open]);
 const trimmed=text.replace(/^\uFEFF/,'').trim();
 const isJson=trimmed.startsWith('{')||trimmed.startsWith('[');
 const needsParse=!!trimmed&&!isJson;
 // 导入成功后补一句「跳过了哪几题」，所以跳过原因要跨一次请求保留
 const pendingIssues=useRef<{index:number,reason:string}[]>([]);
 const importing=useMutation({
  mutationFn:(items:any[])=>api('/api/questions','POST',{items},60000),
  onSuccess:(r:any)=>{
   client.invalidateQueries({queryKey:['bank']});
   client.invalidateQueries({queryKey:['bank-meta']});
   client.invalidateQueries({queryKey:['analytics']});
   onOpenChange(false);
   onImported(t('bank.t252', { p1: r.added }));
   const skipped=pendingIssues.current;pendingIssues.current=[];
   if(skipped.length){
    const shown=skipped.slice(0,3).map(i=>t('bank.t253', { p1: i.index, p2: i.reason })).join('；');
    toast.warning(t('bank.importSkipped', { p1: skipped.length, p2: `${shown}${skipped.length>3?t('bank.t254'):''}` }),{duration:8000});
   }
  },
  onError:(e:any)=>{pendingIssues.current=[];toast.error(e.message);},
 });
 const busy=importing.isPending||documentBusy;
 const canDrop=browserFileDropAvailable();
 async function readDocument(f:File){
  if(busy)return;
  if(f.size>20000000)return toast.error(t('bank.t255'));
  setDocumentBusy(true);
  try{
   setText(await extractDocument(f));
   setFileName(f.name);
   setParsedCount(null);
  }
  catch(error:any){toast.error(error.message||t('bank.t256'));}
  finally{setDocumentBusy(false);}
 }
 function importNow(){
  try{
   const raw=text.replace(/^\uFEFF/,'').trim();
   if(!raw)return toast.error(t('bank.t257'));
   if(!raw.startsWith('{')&&!raw.startsWith('[')){
    const items=parseQuestionText(raw);
    setText(JSON.stringify({items},null,2));
    setParsedCount(items.length);
    toast.success(t('bank.t258', { p1: items.length }));
    return;
   }
   const result=normalizeBank(parseBankJson(raw));
   if(!result.items.length){
    const first=result.issues[0];
    return toast.error(first?t('bank.t110', { p1: first.index, p2: first.reason }):t('bank.t259'));
   }
   pendingIssues.current=result.issues;
   const bank=importBank.trim()||t('bank.t385'),subject=importSubject.trim(),level=importLevel.trim();
   importing.mutate(result.items.map((q:any)=>({...q,bank:q.bank||bank,subject:q.subject||subject,level:q.level||level})));
  }catch(error:any){toast.error(error.message||t('bank.t260'));}
 }
 return <><Dialog open={open} onOpenChange={next=>{if(!next&&busy)return;onOpenChange(next);}}>
  <DialogContent
    className="group/import grid max-h-[90dvh] w-[calc(100%-1.5rem)] grid-rows-[auto_minmax(0,1fr)_auto] gap-0 overflow-hidden p-0 sm:max-w-2xl"
   onInteractOutside={e=>{if(busy)e.preventDefault();}}
   onEscapeKeyDown={e=>{if(busy)e.preventDefault();}}
   {...(canDrop?singleFileDrop(readDocument,busy):{})}
  >
   <DialogHeader className="border-b px-5 py-4">
    <DialogTitle>{t('bank.t261')}</DialogTitle>

   </DialogHeader>
   <div className="min-h-0 overflow-y-auto px-5 py-4">
    {/* TV学堂：一键复制提示词，粘贴到豆包 / ChatGPT 等生成题目，再把结果粘回下方导入 */}
    <div className="mb-4 rounded-xl border border-primary/30 bg-primary/5 p-3">
     <div className="mb-1 text-[13px] font-semibold">{t('bank.t379')}</div>
     <p className="mb-2 text-xs leading-relaxed text-muted-foreground">{t('bank.t380')}</p>
     <Button
      type="button"
      size="sm"
      variant="outline"
      onClick={async () => {
       const prompt = buildQuestionPrompt(importSubject, importLevel);
       const copied = await copyText(prompt);
       if (copied === 'ok') toast.success(t('bank.t382'));
       else setPromptFallback(prompt);
      }}
     >{t('bank.t381')}</Button>
    </div>
    <FieldGroup className="gap-4">
     <Field label={t('bank.t263')}><Input value={importBank} onChange={e=>setImportBank(e.target.value)} placeholder={t('bank.t385')}/></Field>
     <FieldGroup className="grid grid-cols-1 gap-4 sm:grid-cols-2">
      <Field label={t('bank.t264')}><Input list="bank-subjects" value={importSubject} onChange={e=>setImportSubject(e.target.value)} placeholder={t('bank.t206')}/></Field>
      <Field label={t('bank.t265')}><Input list="bank-levels" value={importLevel} onChange={e=>setImportLevel(e.target.value)} placeholder={t('bank.t207')}/></Field>
     </FieldGroup>
     <input className="sr-only" tabIndex={-1} type="file" ref={file} accept=".json,.docx,.pdf,.txt,application/json,text/plain,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document" onChange={e=>{
      const selected=e.currentTarget.files?.[0];
      e.currentTarget.value='';
      if(selected)void readDocument(selected);
     }}/>
     <div className="space-y-2 rounded-lg border border-border/70 bg-muted/25 p-3 group-data-[file-drag]/import:bg-accent">
      <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
       <span className={!parsedCount?'font-medium text-foreground':''}>{t('bank.t266')}</span>
       <span>→</span>
       <span className={parsedCount!==null?'font-medium text-primary':''}>{t('bank.t267')}</span>
      </div>
      <Toolbar className="flex-wrap gap-2">
       <ToolbarGroup><Button type="button" variant="outline" size="sm" disabled={busy} onClick={()=>{if(file.current){file.current.value='';file.current.click();}}}><Upload/>{documentBusy?t('bank.t268'):t('bank.t269')}</Button><span className="max-w-64 truncate text-xs text-muted-foreground">{fileName||t('bank.t270')}</span></ToolbarGroup>
      </Toolbar>
      {canDrop&&<FieldDescription className="hidden can-hover:block">{t('bank.t271')}</FieldDescription>}
     </div>
     {parsedCount!==null&&isJson&&(
      <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/5 px-3 py-2 text-xs leading-5 text-emerald-700 dark:text-emerald-400">{t('bank.t272')} <b>{parsedCount}</b> {t('bank.t273')}</div>
     )}
     <Field label={isJson?t('bank.t274'):t('bank.t275')}>
      <FieldDescription>
       {needsParse
        ?t('bank.t276')
        :t('bank.t277')}
      </FieldDescription>
      <Textarea
       aria-label={t('bank.t278')}
       className="min-h-52 font-mono text-xs"
       placeholder={t('bank.t279')}
       value={text}
       onChange={e=>{setText(e.target.value);if(parsedCount!==null)setParsedCount(null);}}
      />
     </Field>
     <datalist id="bank-subjects">{meta.subjects.map(v=><option key={v} value={v}/>)}</datalist>
     <datalist id="bank-levels">{meta.levels.map(v=><option key={v} value={v}/>)}</datalist>
    </FieldGroup>
   </div>
   <DialogFooter className="border-t px-5 py-3">
    <Button variant="outline" disabled={busy} onClick={()=>onOpenChange(false)}>{t('common.t001')}</Button>
    <Button onClick={importNow} disabled={busy}>
     {importing.isPending
      ?t('bank.t280')
      :needsParse
       ?t('bank.t281')
       :parsedCount!==null
        ?t('bank.t282', { p1: parsedCount })
        :t('bank.t261')}
    </Button>
   </DialogFooter>
  </DialogContent>
 </Dialog>
 <Dialog open={!!promptFallback} onOpenChange={o=>{if(!o)setPromptFallback('');}}>
  <DialogContent className="sm:max-w-2xl">
   <DialogHeader>
    <DialogTitle>{t('bank.t383')}</DialogTitle>
    <DialogDescription>{t('bank.t384')}</DialogDescription>
   </DialogHeader>
   <Textarea readOnly className="min-h-60 font-mono text-xs" value={promptFallback} onFocus={e=>e.currentTarget.select()}/>
   <DialogFooter>
    <Button onClick={()=>setPromptFallback('')}>{t('common.t001')}</Button>
   </DialogFooter>
  </DialogContent>
 </Dialog>
 </>;
}
