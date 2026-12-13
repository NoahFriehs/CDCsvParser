// Rules check against the Firestore emulator (no deploy, demo project):
//   npx firebase-tools emulators:exec --only firestore --project demo-cdc "node scripts/firestore-rules-test.mjs"
// Needs Java 11+ on PATH; the emulator listens on 8080 unless firebase.json says otherwise.
const base=`http://127.0.0.1:${process.env.FIRESTORE_PORT ?? '8080'}/v1/projects/demo-cdc/databases/(default)/documents`;
const tok=uid=>{const b=o=>Buffer.from(JSON.stringify(o)).toString('base64url');return b({alg:'none',typ:'JWT'})+'.'+b({sub:uid,user_id:uid,aud:'demo-cdc',iss:'https://securetoken.google.com/demo-cdc',iat:0,exp:9999999999,auth_time:0,firebase:{sign_in_provider:'password'}})+'.';};
const B64=Buffer.from('abc').toString('base64');
const enc={appSettings:{mapValue:{fields:{x:{stringValue:'1'}}}},payloadCipher:{bytesValue:B64},cipherVersion:{integerValue:'1'},keyModel:{stringValue:'keystore'}};
const pw={...enc,keyModel:{stringValue:'password'},kdfSalt:{bytesValue:B64},kdfIterations:{integerValue:'600000'}};
async function req(m,path,uid,fields){const h={'content-type':'application/json'};if(uid)h.authorization='Bearer '+tok(uid);const r=await fetch(base+path,{method:m,headers:h,body:fields?JSON.stringify({fields}):undefined});return r.status;}
const cases=[
 ['owner write keystore','PATCH','/user/a','a',enc,200],
 ['owner write password','PATCH','/user/a','a',pw,200],
 ['owner read','GET','/user/a','a',null,200],
 ['other read','GET','/user/a','b',null,403],
 ['anon read','GET','/user/a',null,null,403],
 ['other write','PATCH','/user/a','b',enc,403],
 ['plaintext payload','PATCH','/user/a','a',{...enc,payloadCipher:{stringValue:'plain'}},403],
 ['extra field','PATCH','/user/a','a',{...enc,wallets:{stringValue:'x'}},403],
 ['keystore with salt','PATCH','/user/a','a',{...enc,kdfSalt:{bytesValue:B64}},403],
 ['password no salt','PATCH','/user/a','a',{...enc,keyModel:{stringValue:'password'}},403],
 ['missing settings','PATCH','/user/a','a',{payloadCipher:enc.payloadCipher,cipherVersion:enc.cipherVersion,keyModel:enc.keyModel},403],
 ['other collection','PATCH','/other/a','a',enc,403],
 ['other delete','DELETE','/user/a','b',null,403],
 ['owner delete','DELETE','/user/a','a',null,200],
];
let fail=0;for(const [n,m,p,u,f,exp] of cases){const s=await req(m,p,u,f);const ok=s===exp;if(!ok)fail++;console.log(ok?'ok  ':'FAIL',n,s,'expected',exp);}
process.exit(fail?1:0);
