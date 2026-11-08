import { describe, expect, it } from "vitest";
import { render, screen } from "@testing-library/react";
import { Button } from "./Button";

describe("Button", () => {
  it("renders accessible label", () => {
    render(<Button>Save cattle</Button>);
    expect(screen.getByRole("button", { name: "Save cattle" })).toBeInTheDocument();
  });
});
