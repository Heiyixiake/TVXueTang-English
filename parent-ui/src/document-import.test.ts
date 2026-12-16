import assert from 'node:assert/strict';
import {parseQuestionText} from './document-import.ts';
const items=parseQuestionText('1. 2 + 2 = ?\nA. 3\nB. 4\nAnswer: B\nExplanation: Adding gives 4\n2. Select the even numbers\nA. 2 B. 3 C. 4\nAnswer: AC\n3. The Earth is round\nAnswer: True\n4. English word for apple\nAnswer: apple|Apple');
assert.equal(items.length,4);
assert.deepEqual(items[0].a,['3','4']);assert.equal(items[0].k,1);assert.equal(items[0].tip,'Adding gives 4');
assert.deepEqual(items[1].correctIndices,[0,2]);assert.equal(items[2].type,'boolean');
assert.deepEqual(items[3].answers,['apple','Apple']);
assert.throws(()=>parseQuestionText('1. A question without an answer'),/Could not parse section/);
assert.throws(()=>parseQuestionText('1. question\nA. first\nB. second\nAnswer: D'),/Could not parse section/);
assert.throws(()=>parseQuestionText(''),/No extractable text/);
// Legacy Chinese headers are still accepted for imported documents
assert.equal(parseQuestionText('1. 2 + 2 = ?\nA. 3\nB. 4\n答案：B')[0].k,1);
console.log('PASS document parsing: single/multiple/boolean/text, explanations and invalid input');
