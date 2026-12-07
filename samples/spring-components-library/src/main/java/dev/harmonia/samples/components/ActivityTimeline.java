package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import java.util.List;

@Component(name = "activity-timeline", template = "components/activity-timeline.html")
public record ActivityTimeline(@Parameter List<Activity> activities) {
}
