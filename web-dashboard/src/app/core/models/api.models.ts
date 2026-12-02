export interface PageResult<T> {
  readonly content: T[];
  readonly page: number;
  readonly size: number;
  readonly totalElements: number;
  readonly totalPages: number;
}

export interface ProblemDetail {
  readonly type?: string;
  readonly title?: string;
  readonly status?: number;
  readonly detail?: string;
  readonly instance?: string;
  readonly errors?: Record<string, string>;
}

/** Extracts a user-friendly message from Spring Boot RFC 7807 ProblemDetail HTTP errors. */
export function extractProblemMessage(err: unknown, fallback: string): string {
  if (!err || typeof err !== 'object') {
    return fallback;
  }
  const httpErr = err as { error?: unknown; status?: number; message?: string };
  const body = httpErr.error;
  if (body && typeof body === 'object') {
    const problem = body as ProblemDetail;
    if (problem.errors && Object.keys(problem.errors).length > 0) {
      const fields = Object.entries(problem.errors)
        .map(([field, msg]) => `${field}: ${msg}`)
        .join('; ');
      return problem.detail ? `${problem.detail} (${fields})` : fields;
    }
    if (problem.detail) {
      return problem.detail;
    }
    if (problem.title) {
      return problem.title;
    }
  }
  if (httpErr.status === 0) {
    return 'Cannot reach HookRelay API. Verify that event-api is running.';
  }
  return fallback;
}
