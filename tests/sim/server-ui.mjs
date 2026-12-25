// A stand-in for @minecraft/server-ui: forms are recorded and answered by sim.onForm (a test's script of taps).
import { existsSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { checkText, sim } from "./server.mjs";

const RP = join(dirname(fileURLToPath(import.meta.url)), "..", "..", "packs", "Bubie_RP");

export const FormCancelationReason = { UserBusy: "UserBusy", UserClosed: "UserClosed" };

function answer(player, form) {
    sim.forms.push(form);
    const r = sim.onForm ? sim.onForm(player, form) : undefined;
    return Promise.resolve(r === undefined || r === null ? { canceled: true, cancelationReason: FormCancelationReason.UserClosed } : { canceled: false, ...r });
}

export class ActionFormData {
    constructor() {
        this.kind = "action";
        this.titleText = "";
        this.bodyText = "";
        this.buttons = [];
    }
    title(t) {
        checkText(t, "form title");
        this.titleText = t;
        return this;
    }
    body(t) {
        checkText(t, "form body");
        this.bodyText = t;
        return this;
    }
    button(t, icon) {
        checkText(t, "form button");
        // a drawn screen may be given a block's number in place of a picture
        if (typeof icon === "string" && /^-?\d+$/.test(icon) && Number(icon) % 65536 === 0) icon = String(icon);
        else if (icon !== undefined && (typeof icon !== "string" || !icon.startsWith("textures/"))) sim.problems.push(`form button icon ${icon}`);
        // the pack's own pictures have to be in the pack (the game's own cannot be checked from here)
        else if (icon !== undefined && icon.startsWith("textures/bubie/") && !existsSync(join(RP, icon + ".png"))) sim.problems.push(`form button icon ${icon} is not in the resource pack`);
        this.buttons.push({ text: t, icon });
        return this;
    }
    show(player) { return answer(player, this); }
}

export class ModalFormData {
    constructor() {
        this.kind = "modal";
        this.titleText = "";
        this.fields = [];
        this.submit = undefined;
    }
    title(t) {
        checkText(t, "form title");
        this.titleText = t;
        return this;
    }
    _add(type, label, extra) {
        checkText(label, "form field");
        this.fields.push({ type, label, ...extra });
        return this;
    }
    slider(label, min, max, options = {}) {
        if (!(Number.isFinite(min) && Number.isFinite(max) && min <= max)) sim.problems.push(`slider ${min}..${max}`);
        const d = options.defaultValue;
        if (d !== undefined && (!Number.isFinite(d) || d < min || d > max)) sim.problems.push(`slider default ${d} outside ${min}..${max}`);
        if (options.valueStep !== undefined && !(options.valueStep > 0)) sim.problems.push(`slider step ${options.valueStep}`);
        return this._add("slider", label, { min, max, ...options });
    }
    toggle(label, options = {}) {
        if (options.defaultValue !== undefined && typeof options.defaultValue !== "boolean") sim.problems.push("toggle default is not a boolean");
        return this._add("toggle", label, options);
    }
    dropdown(label, items, options = {}) {
        if (!Array.isArray(items) || items.length === 0) sim.problems.push("dropdown without items");
        for (const it of items ?? []) checkText(it, "dropdown item");
        const d = options.defaultValueIndex;
        if (d !== undefined && (!Number.isInteger(d) || d < 0 || d >= items.length)) sim.problems.push(`dropdown default ${d} of ${items.length}`);
        return this._add("dropdown", label, { items, ...options });
    }
    textField(label, placeholder, options = {}) {
        checkText(placeholder, "text field");
        if (options.defaultValue !== undefined && typeof options.defaultValue !== "string") sim.problems.push("text field default is not a string");
        return this._add("text", label, { placeholder, ...options });
    }
    submitButton(t) {
        checkText(t, "form submit");
        this.submit = t;
        return this;
    }
    show(player) { return answer(player, this); }
}
