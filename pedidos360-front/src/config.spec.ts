import { describe, it, expect, vi } from 'vitest';
import { loadConfig, parseConfig } from './config';
export const config = { authority:'http://id.pedidos360.test:8083/realms/pedidos360-local', clientId:'pedidos360-web', redirectUri:'http://localhost:4200/callback', logoutRedirectUri:'http://localhost:4200/', apiBaseUrl:'http://localhost:9080', workerApiBaseUrl:'http://localhost:9080', scopes:'openid pedidos/read pedidos/write' };
describe('runtime configuration', () => {
 it('loads public runtime config without caching and reports missing/non-JSON files safely',async()=> {
  const fetcher=vi.fn().mockResolvedValue(new Response(JSON.stringify(config),{status:200}));
  expect((await loadConfig(fetcher)).clientId).toBe(config.clientId); expect(fetcher).toHaveBeenCalledWith('/assets/config.json',{cache:'no-store',credentials:'omit',signal:expect.any(AbortSignal)});
  fetcher.mockResolvedValue(new Response('<html>missing</html>',{status:404})); await expect(loadConfig(fetcher)).rejects.toThrow(/configuration/i);
  fetcher.mockResolvedValue(new Response('<html>SPA fallback</html>',{status:200})); await expect(loadConfig(fetcher)).rejects.toThrow(/configuration/i);
 });
 it.each([null, {}, {...config, authority:'http://remote.example'}, {...config, clientId:''}, {...config, scopes:'openid pedidos/read'}, {...config, apiBaseUrl:'https://api.example/?token=x'}, {...config, redirectUri:'javascript:alert(1)'}, {...config, logoutDomain:'http://login.example'}])('rejects incomplete or unsafe configuration %j', value => { expect(() => parseConfig(value)).toThrow(/configuration/i); });
 it.each(['fetch','body'])('bounds startup when configuration %s stalls',async phase=> {
  vi.useFakeTimers();
  try {
   const fetcher=vi.fn().mockImplementation(()=>phase==='fetch'?new Promise(()=>{}):Promise.resolve({ok:true,json:()=>new Promise(()=>{})}));
   const pending=loadConfig(fetcher); const assertion=expect(pending).rejects.toThrow(/configuration/i);
   await vi.advanceTimersByTimeAsync(15001); await assertion;
   expect(fetcher.mock.calls[0][1].signal.aborted).toBe(true);
  } finally { vi.useRealTimers(); }
 });
 it.each([{...config,authority:[config.authority]},{...config,redirectUri:[config.redirectUri]},{...config,workerApiBaseUrl:false},{...config,workerApiBaseUrl:null},{...config,clientId:'public\u0000client'}])('rejects malformed public setting types %j',value=> {
  expect(()=>parseConfig(value)).toThrow(/configuration/i);
 });
 it('accepts the configured local Keycloak issuer and gateway origin', () => {
  const parsed=parseConfig(config);
  expect(parsed.authority).toBe('http://id.pedidos360.test:8083/realms/pedidos360-local');
  expect(parsed.apiBaseUrl).toBe('http://localhost:9080');
  expect(parsed.workerApiBaseUrl).toBe('http://localhost:9080');
 });
 it('accepts an independent loopback worker', () => { expect(parseConfig({...config,workerApiBaseUrl:'http://localhost:8081'}).workerApiBaseUrl).toBe('http://localhost:8081'); });
 it('accepts a secure Cognito managed-login domain for logout compatibility', () => { expect(parseConfig({...config,logoutDomain:'https://login.example'})).toMatchObject({logoutDomain:'https://login.example'}); });
 it('validates public settings and defaults the worker to the gateway', () => { expect(parseConfig(config).workerApiBaseUrl).toBe(config.apiBaseUrl); });
});
