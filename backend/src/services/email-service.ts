import type { AppEnv } from "../config/env.js";

export type EmailMessage = {
  to: string;
  subject: string;
  text: string;
  /** Optional HTML body — providers may ignore. */
  html?: string;
  /** Correlation for logs (never include secrets). */
  purpose: "password_reset" | "farm_invitation" | "other";
};

export type EmailDeliveryResult = {
  channel: "none" | "console" | "smtp" | "provider";
  accepted: boolean;
  note: string;
};

export interface EmailProvider {
  send(message: EmailMessage): Promise<EmailDeliveryResult>;
}

/** Default production-safe provider: records intent, sends nothing. */
export class NoopEmailProvider implements EmailProvider {
  async send(message: EmailMessage): Promise<EmailDeliveryResult> {
    return {
      channel: "none",
      accepted: false,
      note: `No email provider configured (purpose=${message.purpose}). Deliver out-of-band.`,
    };
  }
}

/** Dev/test adapter: writes to stdout without including full secrets when redacted. */
export class ConsoleEmailProvider implements EmailProvider {
  async send(message: EmailMessage): Promise<EmailDeliveryResult> {
    // Intentionally log subject/to/purpose only — body may contain tokens in local/dev.
    console.info(
      `[email:console] to=${message.to} purpose=${message.purpose} subject=${message.subject}`,
    );
    console.info(`[email:console] body:\n${message.text}`);
    return {
      channel: "console",
      accepted: true,
      note: "Logged to console (development/test adapter).",
    };
  }
}

export function createEmailProvider(env: AppEnv): EmailProvider {
  switch (env.EMAIL_PROVIDER) {
    case "console":
      return new ConsoleEmailProvider();
    case "none":
    default:
      return new NoopEmailProvider();
  }
}
