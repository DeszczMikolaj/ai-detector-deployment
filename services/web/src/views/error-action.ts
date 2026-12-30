/**
 * What the user can do after an evaluation error (UC-K4, etap IV tab. 11):
 * - "edit": the text itself has to change (413 too long, 422 too short / not Polish),
 *   so the box links to the text field;
 * - "retry": the same text may succeed later (429 limits, 502, 503, 504 cold start),
 *   so the box offers a button that submits the form again, with or without JavaScript;
 * - "none": nothing to offer (other statuses).
 */
export type ErrorAction = "edit" | "retry" | "none";

export function errorAction(status: number): ErrorAction {
  switch (status) {
    case 413:
    case 422:
      return "edit";
    case 429:
    case 502:
    case 503:
    case 504:
      return "retry";
    default:
      return "none";
  }
}
