import { createContext, useContext, useEffect } from "react";
import { useNavigate } from "react-router-dom";

/**
 * Context provided by RequestModal to the request form rendered inside it.
 * It is `null` on regular pages (no request modal).
 */
type RequestModalContextValue = {
  // Closes the request modal. When the form is dirty, shows the cancel
  // confirmation first instead of closing.
  requestClose: () => void;
  setRequestDirty: (dirty: boolean) => void;
};

const RequestModalContext = createContext<RequestModalContextValue | null>(
  null
);

// formState.isDirty compares ALL values against defaultValues,
// dirtyFields only contains fields the user actually changed
function hasDirtyFields(dirtyFields: Record<string, unknown>): boolean {
  return Object.values(dirtyFields).some((value) =>
    typeof value === "object" && value !== null
      ? hasDirtyFields(value as Record<string, unknown>)
      : Boolean(value)
  );
}

// For request forms rendered inside RequestModal reports the form's dirty state
// to the modal and returns the close handler
function useRequestFormClose(form: {
  formState: { dirtyFields: Record<string, unknown> };
}) {
  const context = useContext(RequestModalContext);
  const navigate = useNavigate();
  const isDirty = hasDirtyFields(form.formState.dirtyFields);

  // No dependency array on purpose: the effect is cheap and syncs the
  // dirty state on every render, so the modal never holds a stale value.
  useEffect(() => {
    context?.setRequestDirty(isDirty);
  });

  return context?.requestClose ?? (() => navigate(-1));
}

export { useRequestFormClose, RequestModalContext };
export type { RequestModalContextValue };
