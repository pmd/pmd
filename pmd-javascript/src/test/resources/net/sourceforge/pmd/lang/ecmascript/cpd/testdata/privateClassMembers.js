class Counter {
    #count = 0;
    static #instances;

    #increment() {
        this.#count++;
    }

    static isCounter(o) {
        return #count in o;
    }
}
