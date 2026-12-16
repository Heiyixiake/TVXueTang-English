"""Button platform for the TVXueTang integration."""

from __future__ import annotations

from dataclasses import dataclass

from homeassistant.components.button import ButtonEntity, ButtonEntityDescription
from homeassistant.config_entries import ConfigEntry
from homeassistant.core import HomeAssistant
from homeassistant.exceptions import HomeAssistantError
from homeassistant.helpers.entity_platform import AddEntitiesCallback
from homeassistant.helpers.update_coordinator import CoordinatorEntity

from .client import TVXueTangClientError
from .const import DOMAIN
from .coordinator import TVXueTangCoordinator
from .sensor import build_device_info


@dataclass(frozen=True, kw_only=True)
class TVXueTangButtonEntityDescription(ButtonEntityDescription):
    """Describes a TVXueTang remote control button."""

    action: str
    minutes: int = 0


BUTTONS: tuple[TVXueTangButtonEntityDescription, ...] = (
    TVXueTangButtonEntityDescription(
        key="unlock_30m",
        translation_key="unlock_30m",
        icon="mdi:lock-open-outline",
        action="unlock",
        minutes=30,
    ),
    TVXueTangButtonEntityDescription(
        key="lock_now",
        translation_key="lock_now",
        icon="mdi:lock-outline",
        action="lock",
        minutes=0,
    ),
    TVXueTangButtonEntityDescription(
        key="cancel_override",
        translation_key="cancel_override",
        icon="mdi:restore",
        action="cancel",
        minutes=0,
    ),
    TVXueTangButtonEntityDescription(
        key="credit_add_10m",
        translation_key="credit_add_10m",
        icon="mdi:clock-plus-outline",
        action="credit",
        minutes=10,
    ),
    TVXueTangButtonEntityDescription(
        key="credit_sub_10m",
        translation_key="credit_sub_10m",
        icon="mdi:clock-minus-outline",
        action="credit",
        minutes=-10,
    ),
)


async def async_setup_entry(
    hass: HomeAssistant,
    entry: ConfigEntry,
    async_add_entities: AddEntitiesCallback,
) -> None:
    """Set up TVXueTang control buttons."""
    coordinator: TVXueTangCoordinator = hass.data[DOMAIN][entry.entry_id]
    async_add_entities(
        TVXueTangButton(coordinator, entry, description)
        for description in BUTTONS
    )


class TVXueTangButton(CoordinatorEntity[TVXueTangCoordinator], ButtonEntity):
    """A button that triggers a POST /api/remote control action."""

    _attr_has_entity_name = True
    entity_description: TVXueTangButtonEntityDescription

    def __init__(
        self,
        coordinator: TVXueTangCoordinator,
        entry: ConfigEntry,
        description: TVXueTangButtonEntityDescription,
    ) -> None:
        """Initialise the control button."""
        super().__init__(coordinator)
        self.entity_description = description
        self._attr_unique_id = f"{entry.entry_id}_{description.key}"
        self._attr_device_info = build_device_info(coordinator, entry)

    async def async_press(self) -> None:
        """Send the remote action to TVXueTang."""
        try:
            await self.coordinator.async_remote(
                self.entity_description.action,
                self.entity_description.minutes,
            )
        except TVXueTangClientError as err:
            raise HomeAssistantError(str(err)) from err
