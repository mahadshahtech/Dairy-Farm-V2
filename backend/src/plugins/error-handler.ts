import type { FastifyError, FastifyInstance } from "fastify";
import { ZodError } from "zod";
import { HttpError } from "../lib/http-error.js";

function isFastifyError(error: unknown): error is FastifyError {
  return (
    typeof error === "object" &&
    error !== null &&
    "statusCode" in error &&
    typeof (error as FastifyError).statusCode === "number"
  );
}

export async function registerErrorHandler(app: FastifyInstance) {
  app.setErrorHandler((error, _request, reply) => {
    if (error instanceof ZodError) {
      return reply.status(400).send({
        error: "validation_error",
        message: "Request validation failed",
        details: error.flatten(),
      });
    }

    if (error instanceof HttpError) {
      return reply.status(error.statusCode).send({
        error: error.code,
        message: error.message,
        ...(error.details ? { details: error.details } : {}),
      });
    }

    const statusCode = isFastifyError(error)
      ? (error.statusCode ?? 500)
      : 500;

    if (statusCode >= 500) {
      app.log.error({ err: error }, "Unhandled server error");
      return reply.status(500).send({
        error: "internal_error",
        message: "An unexpected error occurred",
      });
    }

    const message =
      error instanceof Error ? error.message : "Request failed";
    const code =
      isFastifyError(error) && typeof error.code === "string"
        ? error.code
        : "request_error";

    return reply.status(statusCode).send({
      error: code,
      message,
    });
  });
}
