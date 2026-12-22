"""Gerar docs/openapi.json e a referência Markdown: python3 tools/contract.py."""
from pathlib import Path
import re,json
out=Path(__file__).resolve().parents[1]/'docs'
S={'type':'string'};I={'type':'integer'};B={'type':'boolean'};D={'type':'string','format':'date-time'};F={'type':'string','format':'binary'}
def obj(**fields):return {'type':'object','properties':fields}
def arr(t):return {'type':'array','items':t}
def mapping(t):return {'type':'object','additionalProperties':t}
def ref(k):return {'$ref':'#/components/schemas/'+k}
U=ref('User');M=ref('Message');C=ref('Channel');G=ref('Community');A=ref('Session');R=arr(ref('Record'));OK=obj(ok=B);AC=obj(accepted=B)
schemas=dict(User=obj(id=S,name=S,followers_count=I,following_count=I,founder=B,verified=B,founder_icon=S,verified_icon=S,handle=S,created_at=D,website=S,accent=S,pronouns=S,bio=S,avatar=S,banner=S,status=S),Session=obj(user=U,token=S,refresh_token=S,device_id=S,expires_at=D),Community=obj(icon=S,id=S,name=S,roles=mapping(S)),Channel=obj(private=B,owner=S,allowed_roles=arr(S),allowed_users=arr(S),type=dict(type="string",enum=["text","forum","voice"]),id=S,name=S,mood=S,category=S,minimum=S,community=S,participants=arr(S)),Message=obj(id=I,voice=obj(duration_ms=I,type=S,size=I),text=S,author=U,sent_at=D,edited_at=D,deleted=B,pinned=B,reply_to=I,attachment=S,sticker=S,reactions=mapping(arr(S)),poll=obj(options=arr(S),votes=mapping(I),closed=B)),Record=obj(actor=S,community=S,target=S,action=S,at=D),Notice=obj(id=S,recipient=S,kind=S,**{'from':S},channel=S,message=I,at=D),Error=obj(error=S))
for k,fields in dict(User='id name',Session='token refresh_token expires_at user device_id',Message='id text author sent_at',Channel='id name mood',Community='id name roles',Error='error').items():schemas[k]['required']=fields.split()
schemas['Community']['properties']['custom']=mapping(obj(name=S,base=S,color=S))
paths={};doc={'openapi':'3.0.3','info':{'title':'Tako API','version':'1.0.0','description':'API HTTP v1. Consulte INTEGRACAO.md para WebSocket, autenticação e sincronização.'},'servers':[{'url':'/'}],'security':[{'bearer':[]}],'components':{'schemas':schemas,'securitySchemes':{'bearer':{'type':'http','scheme':'bearer'}}},'paths':paths}
lines=['# Referência HTTP do Tako','','Gerada por `python3 tools/contract.py`. `?` indica campo opcional. Corpos JSON, salvo os arquivos. Nomes entre chaves são parâmetros do caminho. Veja os modelos completos em [openapi.json](openapi.json) e os fluxos em [INTEGRACAO.md](INTEGRACAO.md).']
def section(name):
 global tag
 tag=name;lines.extend(['','## '+name,'','Método e rota | Autorização | Corpo ou consulta | Sucesso | Função','---|---|---|---|---'])
def typ(t):
 if '$ref' in t:return t['$ref'].split('/')[-1]
 if t.get('format')=='binary':return 'binário'
 if 'items' in t:return typ(t['items'])+'[]'
 if 'properties' in t:return '{'+', '.join(t['properties'])+'}'
 if 'additionalProperties' in t:return 'mapa de '+typ(t['additionalProperties'])
 return t['type']
def add(method,path,title,result= B,fields='',status=200,public=False,query='',extra=None):
 url=path if path.startswith('/') else '/v1/'+path
 args=[{'in':'path','name':x,'required':True,'schema':I if x=='number' else S} for x in re.findall(r'{(\w+)}',url)]
 for x in query.split():args.append({'in':'query','name':x,'schema':I if x in ('after','offset') else S})
 op={'tags':[tag],'summary':title,'operationId':method.lower()+''.join(x.title() for x in re.findall('[a-zA-Z0-9]+',url)),'parameters':args,'responses':{}}
 if public:op['security']=[]
 if fields:
  if fields=='binary':body=F;mime='application/octet-stream'
  else:
   keys=[k.rstrip('?') for k in fields.split()];required=[k for k in fields.split() if not k.endswith('?')];mime='application/json';body=obj(**{k:B if k=="private" else I if k in ('reply_to','through','choice','duration_ms','offset') else arr(S) if k in ('participants','options','allowed_roles','allowed_users') else S for k in keys})
   if required:body['required']=required
   if path=='login':body['anyOf']=[{'required':['email']},{'required':['handle']}]
   if path.endswith('/messages'):body['anyOf']=[{'required':[x]} for x in ('text','sticker','attachment')]
  op['requestBody']={'required':True,'content':{mime:{'schema':body}}}
 results={status:result,**(extra or {})}
 for code,t in results.items():
  resp={'description':title}
  if t:resp['content']={'*/*' if t==F else 'application/json':{'schema':t}}
  op['responses'][str(code)]=resp
 op['responses']['default']={'description':'Erro da API. Consulte a tabela de códigos do guia.','content':{'application/json':{'schema':ref('Error')}}}
 paths.setdefault(url,{})[method.lower()]=op
 lines.append(f'`{method} {url}` | '+('Pública' if public else 'Bearer')+' | '+(fields or ('query: '+query if query else '—'))+' | '+', '.join(str(c)+' '+(typ(t) if t else 'Upgrade') for c,t in results.items())+' | '+title)
section('Páginas da conta')
for path,title in [('/esqueci-senha','Solicitar código de recuperação por e-mail'),('/confirmar-email','Página HTML de confirmação de e-mail'),('/redefinir-senha','Página HTML de redefinição de senha')]:
 add('GET',path,title,S,public=True)
 paths[path]['get']['responses']['200']['content']={'text/html':{'schema':S}}
section('Conta e sessão')
add('GET','/health','Processo ativo, sem testar dependências',obj(status=S),public=True)
add('POST','guests','Entrar como convidado',A,'name device?',201,True)
add('POST','register','Cadastrar; com e-mail exige confirmação',A,'name handle password email? device?',201,True,extra={202:obj(verification_required=B)})
add('POST','login','Usar handle ou email. OTP se 2FA ativo. Reenvio automático se pendente',A,'handle? email? password otp? device?',201,True,extra={403:obj(error=S,verification_required=B,resend_queued=B,retry_after=I)})
add('POST','refresh','Renovar e substituir o par anterior',A,'refresh_token',201,True)
add('POST','email','Vincular e-mail a conta sem endereço confirmado',AC,'email password otp?',202)
add('POST','verify','Confirmar e-mail',OK,'email code',200,True)
for path,text in [('resend','Reenviar confirmação'),('forgot','Solicitar recuperação')]:add('POST',path,text,AC,'email',202,True)
add('POST','reset','Trocar senha com código recebido e encerrar sessões',OK,'email code password otp?',200,True)
add('GET','security','Estado da segurança da conta',obj(admin=B,email=S,verified=B,two_factor=B))
add('POST','2fa/setup','Iniciar TOTP',obj(secret=S,uri=S),'password')
add('POST','2fa/enable','Ativar e mostrar códigos uma única vez',obj(recovery_codes=arr(S)),'otp')
add('POST','2fa/disable','Desativar e encerrar sessões',OK,'password otp')
add('GET','devices','Dispositivos renováveis',arr(obj(id=S,device=S,current=B,expires_at=D)))
add('DELETE','devices/{device}','Revogar dispositivo',OK);add('DELETE','session','Sair e invalidar renovação',OK)
section('Pessoas e conversas privadas')
add('GET','me','Meu perfil',U);add('PATCH','me','Editar só os campos enviados; handle ou username, nunca ambos',U,'name? handle? username? bio? status? pronouns? accent? website? avatar? banner?');add('GET','users/{user}','Consultar perfil pelo ID',U)
patch=paths['/v1/me']['patch']['requestBody']['content']['application/json']['schema']
patch.update(minProperties=1,additionalProperties=False)
patch['not']={'required':['handle','username']}
for field,limit in [('name',32),('bio',500),('status',120),('pronouns',40)]:patch['properties'][field]=dict(S,maxLength=limit)
for kind,limit in [('avatar',4),('banner',8)]:
 add('PUT','me/'+kind,f'Enviar {kind} como JPEG ou PNG, até {limit} MiB',U,'binary')
 paths['/v1/me/'+kind]['put']['requestBody']['content']={t:{'schema':F} for t in ['image/png','image/jpeg','application/octet-stream']}
 add('DELETE','me/'+kind,'Remover '+kind,U)
 add('GET','users/{user}/'+kind,'Baixar '+kind+' do perfil com Bearer',F,query='v')
add('GET','friends','Amigos e pedidos',obj(friends=arr(U),incoming=arr(U),outgoing=arr(U)));add('POST','friends/{user}','Pedir ou aceitar amizade',obj(friends=B));add('DELETE','friends/{user}','Remover amizade ou cancelar pedido')
add('GET','blocks','IDs bloqueados',arr(S));add('PUT','blocks/{user}','Bloquear');add('DELETE','blocks/{user}','Desbloquear')
add('POST','dm/{user}','Abrir ou criar DM com amigo',C,status=201,extra={200:C});add('POST','groups','Criar conversa com 2 a 9 amigos além do autor',C,'name participants',201)
section('Comunidades e moderação');g='communities/{group}/'
add('PUT',g+'icon','Dono/admin: PNG ou JPEG bruto até 4 MiB',obj(icon=S),'binary')
add('DELETE',g+'icon','Dono/admin: remover foto',obj(icon=S))
add('GET',g+'icon','Foto para membros',F,query='v')
add('GET','communities','Minhas comunidades',arr(G));add('POST','communities','Criar comunidade',G,'name',201);add('POST',g+'invites','Convite de uso único por admin ou dono',obj(code=S),status=201);add('POST','join/{code}','Entrar por convite',G);add('PUT',g+'roles/{user}','Dono atribui admin, moderator, member ou ID de cargo personalizado',G,'role')
for path in ('reports','audit'):add('GET',g+path,'Consultar denúncias' if path=='reports' else 'Consultar auditoria',R)
add('POST',g+'reports/{user}','Denunciar membro',B,'reason',201)
for m,p,t in [('POST','kick/{user}','Expulsar'),('PUT','bans/{user}','Banir'),('DELETE','bans/{user}','Desbanir'),('POST','transfer/{user}','Transferir propriedade'),('DELETE','membership','Sair da comunidade')]:add(m,g+p,t)
section('Canais e atividades');c='channels/{id}/';m=c+'messages/{number}'
add('GET','channels','Canais acessíveis e DMs',arr(C));add('POST','channels','Criar canal pessoal ou de comunidade',C,'name mood community? category? minimum? type? private? allowed_users? allowed_roles?',201)
add('GET','pulse','Mensagens nos últimos 15 minutos por canal',mapping(I));add('GET','inbox','Não lidas por canal',mapping(I));add('GET','notifications','Últimos 100 avisos',arr(ref('Notice')));add('DELETE','notifications/{notice}','Dispensar aviso');add('POST',c+'read','Avançar cursor de leitura',I,'through');add('PUT',c+'mute','Silenciar avisos');add('DELETE',c+'mute','Reativar avisos')
section('Chat e mídia')
add('GET',c+'topics','Até 50 tópicos do fórum em ordem crescente',arr(M),query='after')
add('GET',c+'messages','Até 100 em ordem crescente. wait=1 espera até 20 s',arr(M),query='after wait');add('POST',c+'messages','Texto, figurinha ou anexo. Para enquetes inclua texto e opções',M,'text? reply_to? attachment? sticker? options? kind? duration_ms?',201)
add('GET',c+'search','Até 100 recentes. Use 1 nos filtros ativos',arr(M),query='q pinned starred');add('PATCH',m,'Editar texto próprio',M,'text');add('DELETE',m,'Remover conteúdo mantendo o ID',M);add('POST',m+'/reactions','Alternar reação',M,'emoji')
for p,t,res in [('pin','fixação',M),('star','favorito privado',B)]:
 for method,v in [('PUT','Adicionar'),('DELETE','Remover')]:add(method,m+'/'+p,v+' '+t,res)
add('GET',m+'/thread','Raiz e respostas descendentes, até 100',arr(M),query='after');add('PUT',m+'/vote','Votar ou trocar voto público, índice a partir de 0',M,'choice');add('DELETE',m+'/vote','Retirar voto',M);add('PUT',m+'/close','Autor encerra enquete',M)
add('POST',c+'files','Enviar bytes crus, até 8 MiB',obj(id=S,file=obj(channel=S,owner=S,size=I,type=S,cloud=B,encrypted=B)),'binary',201);add('GET','files/{file}','Baixar arquivo do canal',F);add('GET',c+'live','WebSocket: envie token no primeiro frame em 8 s',None,status=101,public=True)
section('Integrações e administração')
add('POST',c+'meeting','Obter autorização de entrada LiveKit para o canal',obj(url=S,room=S,token=S,expires_at=D))
add('POST',g+'roles','Dono cria cargo com cor hexadecimal e nível base',obj(id=S,role=obj(name=S,base=S,color=S)),'name base color',201)
add('GET','push','Configuração local e registro do dispositivo atual',obj(configured=B,registered=B));add('POST','push/test','Teste exclusivo para o próprio dispositivo; aceite não garante entrega',obj(accepted=B))
add('PUT','push','Registrar token FCM neste dispositivo',B,'token');add('DELETE','push','Remover registro FCM')
add('GET','admin/stats','Contadores globais para administradores',mapping(I));add('GET','admin/reports','Denúncias por ID',mapping(ref('Record')));add('DELETE','admin/reports/{report}','Resolver denúncia e registrar ação')
section('Diretório e gestão')
add('GET','users/search','Prefixo de handle, 3 a 24 caracteres, até 25 perfis',arr(U),query='q')
paths['/v1/users/search']['get']['parameters'][0].update(required=True)
add('GET','friends/{user}','Estado: none, incoming, outgoing ou friends',obj(status=S))
add('GET','dms','Conversas privadas individuais e em grupo',arr(C))
add('DELETE','notifications','Dispensar todos os meus avisos, inclusive além dos 100 exibidos')
add('GET','me/mutes','IDs dos canais silenciados acessíveis',arr(S))
add('GET',g[:-1],'Consultar comunidade da qual faço parte',G)
add('PATCH',g[:-1],'Admin ou dono altera nome da comunidade',G,'name')
add('GET',g+'members','Perfis de membros, sem bloqueados',arr(U));add('GET',g+'channels','Canais visíveis desta comunidade',arr(C))
add('GET',g+'invites','Admin ou dono lista códigos ativos',arr(S));add('DELETE',g+'invites/{code}','Admin ou dono revoga convite');add('GET',g+'bans','Admin ou dono lista IDs banidos',arr(S))
add('GET',c[:-1],'Detalhes do canal',C);add('PATCH',c[:-1],'Admin ou dono edita canal da comunidade; omitir categoria limpa o campo',C,'name mood category? private? allowed_users? allowed_roles?')
add('GET',m,'Consultar uma mensagem, inclusive marcador de exclusão',M);add('GET',c+'online','IDs com WebSocket ativo neste canal',mapping(B));add('GET',c+'read','Último ID lido por mim, zero se não marcado',I)
section('Conversas e ligações no aplicativo')
schemas['Call']=obj(id=S,channel=S,caller=S,callee=S,kind=dict(S,enum=['audio','video']),state=dict(S,enum=['ringing','active','declined','cancelled','ended','missed']),created_at=D,expires_at=D,accepted_at=D,ended_at=D)
schemas['Conversation']=obj(channel=C,members=arr(U),last_message={'allOf':[M],'nullable':True,'type':'object'},unread=I,read_through=mapping(I),muted=B)
add('GET','conversations','Caixa de entrada das DMs em ordem de atividade',arr(ref('Conversation')))
add('GET','events','WebSocket pessoal: envie token no primeiro frame em 8 segundos',None,status=101,public=True)
add('POST','dms/{id}/calls','Ligar para amigo na DM individual',ref('Call'),'kind',201)
paths['/v1/dms/{id}/calls']['post']['requestBody']['content']['application/json']['schema']['properties']['kind']=dict(S,enum=['audio','video'])
add('GET','calls','Histórico recente; active=1 filtra ligações em curso ou chamando',arr(ref('Call')),query='active')
add('GET','calls/{call}','Consultar ligação',ref('Call'))
for action,title in [('accept','Atender'),('decline','Recusar'),('end','Cancelar ou desligar')]:add('POST','calls/{call}/'+action,title,ref('Call'))
add('POST','calls/{call}/meeting','Obter token LiveKit para ligação aceita',obj(url=S,room=S,token=S,expires_at=D))
section('Seguidores e relacionamentos')
relationship=obj(following=B,follows_you=B,friends=B)
add('GET','users/{user}/relationship','Consultar vínculo sem alterar amizade',relationship)
add('PUT','users/{user}/follow','Seguir uma conta',relationship)
add('DELETE','users/{user}/follow','Deixar de seguir',relationship)
add('DELETE','me/followers/{user}','Remover um seguidor',relationship)
for path,title in [('followers','Seguidores'),('following','Seguindo')]:add('GET','users/{user}/'+path,title+' em páginas de 50',arr(U),query='offset')
for key,label in [('founder','Fundador'),('verified','Influência — 100 mil seguidores')]:
 path='badges/'+key+'.png'
 add('GET',path,'Selo PNG: '+label,F,public=True)
 paths['/v1/'+path]['get']['responses']['200']['content']={'image/png':{'schema':F}}
(out/'openapi.json').write_text(json.dumps(doc,indent=2,ensure_ascii=False)+'\n');(out/'ROTAS.md').write_text('\n'.join(lines)+'\n')
# README is the source of the integration manual, including the inline route index.
readme=out.parent/'README.md'
manual=readme.read_text().split('<!-- ROUTES -->')[0]
assert '<a id="rotas"></a>' in manual
index='## Referência HTTP completa\n\n`?` indica campo opcional. Corpos JSON, salvo os arquivos. Chaves são parâmetros do caminho. A rota WebSocket exige o token no primeiro frame.\n'
readme.write_text(manual+'<!-- ROUTES -->\n'+index+'\n'.join(lines[3:]).replace('\n## ','\n### ')+'\n')
(out/'INTEGRACAO.md').write_text(manual.split('<a id="rotas">')[0].replace('src="badges/','src="/v1/badges/').replace('/v1/badges/dono.png','/v1/badges/founder.png').replace('/v1/badges/influencia.png','/v1/badges/verified.png').replace('(docs/openapi.json)','(openapi.json)').replace('](#rotas)','](ROTAS.md)'))
