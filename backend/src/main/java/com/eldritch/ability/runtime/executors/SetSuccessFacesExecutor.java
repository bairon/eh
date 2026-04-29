package com.eldritch.ability.runtime.executors;

import com.eldritch.ability.rule.EffectSpec;
import com.eldritch.ability.runtime.EffectExecutor;
import com.eldritch.ability.runtime.ResolutionContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Component
public class SetSuccessFacesExecutor implements EffectExecutor {
    @Override
    public String operation() {
        return "set_success_faces";
    }

    @Override
    public void apply(EffectSpec spec, ResolutionContext context) {
        context.check().ifPresent(check -> {
            List<Integer> faces = parseFaces(spec.getPayload().getOrDefault("faces", spec.getValue()));
            check.setSuccessFaces(faces);
        });
    }

    @SuppressWarnings("unchecked")
    private List<Integer> parseFaces(Object raw) {
        List<Integer> out = new ArrayList<>();
        if (raw instanceof Collection<?> c) {
            for (Object o : c) {
                if (o instanceof Number n) {
                    out.add(n.intValue());
                } else if (o != null) {
                    try {
                        out.add(Integer.parseInt(o.toString().trim()));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } else if (raw instanceof Number n) {
            out.add(n.intValue());
        }
        return out;
    }
}

