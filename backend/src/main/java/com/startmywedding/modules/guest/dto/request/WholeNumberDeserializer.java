package com.startmywedding.modules.guest.dto.request;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;

/**
 * Takes only a whole JSON number. By default Jackson cuts 100.5 to 100 and reads "" as null;
 * here both are a malformed body (400). A real null still means "no value".
 */
class WholeNumberDeserializer extends StdDeserializer<Integer> {

    WholeNumberDeserializer() {
        super(Integer.class);
    }

    @Override
    public Integer deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_NUMBER_INT)) {
            return context.reportInputMismatch(this, "must be a whole number");
        }
        return parser.getIntValue();
    }
}
