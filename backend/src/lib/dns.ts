import { Resolver } from 'node:dns/promises';

/**
 * DNS resolver interfaces. Production uses node:dns/promises through
 * NodeDnsResolvers; tests inject fakes via factory/constructor injection so
 * no network is needed.
 */

export interface TxtResolver {
  /** Resolve TXT records. Each record is an array of character-string chunks. */
  resolveTxt(name: string): Promise<string[][]>;
}

export interface CnameResolver {
  /** Resolve CNAME targets for the given name. */
  resolveCname(name: string): Promise<string[]>;
}

export class NodeDnsResolvers implements TxtResolver, CnameResolver {
  private readonly resolver: Resolver;

  constructor(timeoutMs = 4000) {
    this.resolver = new Resolver({ timeout: timeoutMs, tries: 2 });
  }

  resolveTxt(name: string): Promise<string[][]> {
    return this.resolver.resolveTxt(name);
  }

  resolveCname(name: string): Promise<string[]> {
    return this.resolver.resolveCname(name);
  }
}

export function createNodeDnsResolvers(timeoutMs = 4000): NodeDnsResolvers {
  return new NodeDnsResolvers(timeoutMs);
}

/** Default production singletons (overridable per-app via buildApp options). */
export const defaultTxtResolver: TxtResolver = createNodeDnsResolvers();
export const defaultCnameResolver: CnameResolver = createNodeDnsResolvers();
