import {
  getHeader,
  getQueryParam,
  handleOptions,
  sendJson,
} from "../../../../lib/http.mjs";
import { deleteSubmission } from "../../../../lib/store.mjs";

export default async function handler(req, res) {
  if (handleOptions(req, res)) return;
  if (req.method !== "DELETE") {
    return sendJson(res, 405, { error: "Method not allowed" });
  }

  const code = getQueryParam(req, "code");
  const id = getQueryParam(req, "id");
  if (!code || !id) {
    return sendJson(res, 400, { error: "Missing blend code or submission id." });
  }

  try {
    const result = await deleteSubmission(code, id, {
      hostSecret: getHeader(req, "x-host-secret"),
      editToken: getHeader(req, "x-edit-token"),
    });

    if (result.error === "not_found") {
      return sendJson(res, 404, { error: "Blend room not found." });
    }
    if (result.error === "submission_not_found") {
      return sendJson(res, 404, { error: "Submission not found." });
    }
    if (result.error === "forbidden") {
      return sendJson(res, 403, { error: "Not authorized to remove this playlist." });
    }

    return sendJson(res, 200, { deleted: true });
  } catch (err) {
    console.error("Delete submission error:", err);
    return sendJson(res, 500, { error: err.message || "Failed to delete submission." });
  }
}
